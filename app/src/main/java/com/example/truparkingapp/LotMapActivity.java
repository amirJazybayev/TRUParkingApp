package com.example.truparkingapp;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.Marker;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shows every active lot as a marker on a map of the TRU Kamloops campus.
 * A green marker means the lot has at least one free spot, red means it is full.
 * Free counts come from the spot documents (same as the lot list), so the
 * markers update live as spots change.
 *
 * This screen only shows where lots are. It does not give directions.
 */
public class LotMapActivity extends BaseActivity implements OnMapReadyCallback {

    /** Optional: id of a lot to zoom to and highlight when the map opens. */
    public static final String EXTRA_LOT_ID = "lotId";

    private static final String TAG = "LotMapActivity";
    private static final LatLng TRU_CAMPUS = new LatLng(50.6713, -120.3646);
    private static final float CAMPUS_ZOOM = 16f;
    private static final float LOT_ZOOM = 18f;

    private final LotRepository lotRepository = new LotRepository();
    private ListenerRegistration lotsRegistration;
    private final Map<String, ListenerRegistration> spotRegistrations = new HashMap<>();
    private final Map<String, SpotCounts> liveCounts = new HashMap<>();
    private final Map<String, Lot> lotsById = new HashMap<>();
    private final Map<String, Marker> markers = new HashMap<>();

    private GoogleMap map;
    private TextView errorBanner;
    private String focusLotId;
    private boolean focusDone;

    public static Intent newIntent(Context context, String lotId) {
        Intent intent = new Intent(context, LotMapActivity.class);
        if (lotId != null) {
            intent.putExtra(EXTRA_LOT_ID, lotId);
        }
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_lot_map);
        WindowInsetsHelper.padForSystemBarsAndKeyboard(findViewById(R.id.lot_map_root));

        MaterialToolbar toolbar = findViewById(R.id.toolbar_lot_map);
        toolbar.setNavigationOnClickListener(v -> finish());

        errorBanner = findViewById(R.id.text_lot_map_error);
        focusLotId = getIntent().getStringExtra(EXTRA_LOT_ID);

        SupportMapFragment fragment = (SupportMapFragment)
                getSupportFragmentManager().findFragmentById(R.id.fragment_lot_map);
        if (fragment != null) {
            fragment.getMapAsync(this);
        }
    }

    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {

        map = googleMap;

        map.getUiSettings().setZoomControlsEnabled(true);

        map.getUiSettings().setMapToolbarEnabled(false);

        map.moveCamera(
                CameraUpdateFactory.newLatLngZoom(
                        TRU_CAMPUS,
                        CAMPUS_ZOOM
                )
        );

        // Open the parking grid when the user
        // taps the marker's information window.
        map.setOnInfoWindowClickListener(marker -> {

            String lotId = (String) marker.getTag();

            if (lotId == null) {
                return;
            }

            Lot lot = lotsById.get(lotId);

            if (lot != null) {

                startActivity(
                        SpotGridActivity.newIntent(this, lot)
                );
            }
        });

        startListening();
    }

    @Override
    protected void onStart() {
        super.onStart();
        startListening();
    }

    @Override
    protected void onStop() {
        super.onStop();
        LotRepository.stopListening(lotsRegistration);
        lotsRegistration = null;
        for (ListenerRegistration registration : spotRegistrations.values()) {
            LotRepository.stopListening(registration);
        }
        spotRegistrations.clear();
    }

    /** Starts the lots listener once both the screen is visible and the map is ready. */
    private void startListening() {
        if (map == null || lotsRegistration != null) {
            return;
        }
        lotsRegistration = lotRepository.listenToLots(new LotRepository.Listener<List<Lot>>() {
            @Override
            public void onChanged(List<Lot> lots) {
                errorBanner.setVisibility(View.GONE);
                showLots(lots);
            }

            @Override
            public void onError(Exception e) {
                showLoadError(e);
            }
        });
    }

    private void showLots(List<Lot> lots) {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < lots.size(); i++) {
            Lot lot = lots.get(i);
            String lotId = lot.getId();
            ids.add(lotId);
            lotsById.put(lotId, lot);

            Marker marker = markers.get(lotId);
            LatLng position = positionOf(lot, i);
            if (marker == null) {
                marker = map.addMarker(new MarkerOptions().position(position));
                if (marker != null) {
                    marker.setTag(lotId);
                    markers.put(lotId, marker);
                }
            } else {
                marker.setPosition(position);
            }
            updateMarker(lotId);
            watchSpotsOf(lotId);
        }
        removeMissingLots(ids);
        focusRequestedLot();
    }

    /** One spots listener per lot so the free count matches the lot list and grid. */
    private void watchSpotsOf(String lotId) {
        if (spotRegistrations.containsKey(lotId)) {
            return;
        }
        spotRegistrations.put(lotId, lotRepository.listenToSpots(lotId,
                new LotRepository.Listener<List<Spot>>() {
                    @Override
                    public void onChanged(List<Spot> spots) {
                        // A lot with no spot documents yet keeps the numbers on its lot document.
                        if (spots.isEmpty()) {
                            liveCounts.remove(lotId);
                        } else {
                            liveCounts.put(lotId, SpotCounts.of(spots));
                        }
                        updateMarker(lotId);
                    }

                    @Override
                    public void onError(Exception e) {
                        // The marker keeps showing the lot document's numbers.
                    }
                }));
    }

    private void removeMissingLots(Set<String> ids) {
        Iterator<Map.Entry<String, Marker>> it = markers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Marker> entry = it.next();
            String lotId = entry.getKey();
            if (!ids.contains(lotId)) {
                entry.getValue().remove();
                LotRepository.stopListening(spotRegistrations.remove(lotId));
                liveCounts.remove(lotId);
                lotsById.remove(lotId);
                it.remove();
            }
        }
    }

    /** Sets a lot marker's title, "X of Y spots free" snippet and green/red colour. */
    private void updateMarker(String lotId) {
        Marker marker = markers.get(lotId);
        Lot lot = lotsById.get(lotId);
        if (marker == null || lot == null) {
            return;
        }
        SpotCounts counts = countsFor(lot);
        marker.setTitle(lot.getName());
        marker.setSnippet(
                counts.free + " of " + counts.total
                        + " spots available • Tap to view"
        );        marker.setIcon(BitmapDescriptorFactory.defaultMarker(counts.free > 0
                ? BitmapDescriptorFactory.HUE_GREEN
                : BitmapDescriptorFactory.HUE_RED));
        if (marker.isInfoWindowShown()) {
            marker.showInfoWindow(); // redraw with the new snippet
        }
    }

    /** Counts from the spots if they have loaded, otherwise from the lot document. */
    private SpotCounts countsFor(Lot lot) {
        SpotCounts live = liveCounts.get(lot.getId());
        if (live != null) {
            return live;
        }
        int total = Math.max(lot.getTotalSpots(), 0);
        return new SpotCounts(Math.max(0, Math.min(lot.getFreeSpots(), total)), total);
    }

    /**
     * The lot's stored location, or a placeholder near campus when the lot
     * document has no latitude/longitude yet.
     */
    private LatLng positionOf(Lot lot, int index) {
        double lat = lot.getLatitude();
        double lng = lot.getLongitude();
        if (lat != 0 && lng != 0) {
            return new LatLng(lat, lng);
        }
        // TODO: Replace with real coordinates once latitude/longitude are added to the
        //  lot documents in Firestore. Until then each lot gets its own spot on a small
        //  ring around the campus centre so the markers do not overlap.
        Log.w(TAG, "Lot " + lot.getId() + " has no coordinates, using a placeholder");
        double angle = index * (2 * Math.PI / 6);
        double ring = 0.0015 * (1 + index / 6);
        return new LatLng(TRU_CAMPUS.latitude + ring * Math.cos(angle),
                TRU_CAMPUS.longitude + ring * 1.5 * Math.sin(angle));
    }

    /** Zooms to the lot passed in EXTRA_LOT_ID (once) and opens its info window. */
    private void focusRequestedLot() {
        if (focusDone || focusLotId == null) {
            return;
        }
        Marker marker = markers.get(focusLotId);
        if (marker == null) {
            return;
        }
        focusDone = true;
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(marker.getPosition(), LOT_ZOOM));
        marker.showInfoWindow();
    }

    private void showLoadError(Exception e) {
        boolean offline = e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode()
                == FirebaseFirestoreException.Code.UNAVAILABLE;
        errorBanner.setText(offline ? R.string.error_no_internet : R.string.error_generic);
        errorBanner.setVisibility(View.VISIBLE);
    }
}
