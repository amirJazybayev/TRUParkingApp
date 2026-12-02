package com.example.truparkingapp;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.Blob;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Transaction;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

public class UserRepository {

    public interface Callback<T> {
        void onSuccess(T result);

        void onError(Exception e);
    }

    /** Thrown when the chosen username already belongs to someone. */
    public static class UsernameTakenException extends Exception {
        public UsernameTakenException() {
            super("Username taken");
        }
    }

    private static final String USERS = "users";
    private static final String USERNAMES = "usernames";

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    public FirebaseUser getCurrentUser() {
        return auth.getCurrentUser();
    }

    public Task<User> loadProfile(String uid) {
        return db.collection(USERS).document(uid).get()
                .onSuccessTask(document -> Tasks.forResult(document.toObject(User.class)));
    }

    public Task<Void> updatePersonalDetails(String uid, String fullName, String truId,
                                            String licensePlate, String vehicleMake, String vehicleModel,
                                            boolean photoChanged, byte[] photo) {
        DocumentReference profile = db.collection(USERS).document(uid);
        Map<String, Object> details = new HashMap<>();
        details.put("fullName", fullName);
        details.put("truId", truId);
        details.put("licensePlate", licensePlate);
        details.put("vehicleMake", vehicleMake);
        details.put("vehicleModel", vehicleModel);
        if (photoChanged) {
            details.put("profilePhoto", photo == null ? FieldValue.delete() : Blob.fromBytes(photo));
        }

        // Transactions require a server connection, so an offline save can fail and be retried.
        return db.runTransaction(transaction -> {
            transaction.update(profile, details);
            return null;
        });
    }

    public void isUsernameAvailable(String username, Callback<Boolean> callback) {
        db.collection(USERNAMES)
                .document(UsernameValidator.toKey(username))
                .get()
                .addOnSuccessListener(doc -> callback.onSuccess(!doc.exists()))
                .addOnFailureListener(callback::onError);
    }

    /**
     * Sign-up flow: check the username, create the login, then claim the
     * username and save the profile in one transaction. If the claim fails the
     * new login is deleted again so the email can be reused.
     */
    public void signUp(String email, String password, String username, String userType,
                       Callback<FirebaseUser> callback) {
        // A guest session must not carry over into the new account.
        FirebaseUser current = auth.getCurrentUser();
        if (current != null && current.isAnonymous()) {
            auth.signOut();
        }

        isUsernameAvailable(username, new Callback<Boolean>() {
            @Override
            public void onSuccess(Boolean available) {
                if (!available) {
                    callback.onError(new UsernameTakenException());
                    return;
                }
                auth.createUserWithEmailAndPassword(email, password)
                        .addOnSuccessListener(result -> claimUsernameAndSaveProfile(
                                result.getUser(), username.trim(), email, userType, callback))
                        .addOnFailureListener(callback::onError);
            }

            @Override
            public void onError(Exception e) {
                callback.onError(e);
            }
        });
    }

    private void claimUsernameAndSaveProfile(FirebaseUser user, String username, String email,
                                             String userType, Callback<FirebaseUser> callback) {
        DocumentReference nameRef = db.collection(USERNAMES).document(UsernameValidator.toKey(username));
        DocumentReference userRef = db.collection(USERS).document(user.getUid());

        db.runTransaction((Transaction.Function<Void>) transaction -> {
                    DocumentSnapshot existing = transaction.get(nameRef);
                    if (existing.exists()) {
                        throw new FirebaseFirestoreException("Username taken",
                                FirebaseFirestoreException.Code.ALREADY_EXISTS);
                    }
                    Map<String, Object> claim = new HashMap<>();
                    claim.put("uid", user.getUid());
                    transaction.set(nameRef, claim);
                    transaction.set(userRef, new User(user.getUid(), username, email, userType));
                    return null;
                })
                .addOnSuccessListener(unused -> {
                    user.sendEmailVerification();
                    callback.onSuccess(user);
                })
                .addOnFailureListener(e -> {
                    Exception reported = isAlreadyExists(e) ? new UsernameTakenException() : e;
                    user.delete().addOnCompleteListener(task -> {
                        auth.signOut();
                        callback.onError(reported);
                    });
                });
    }

    private static boolean isAlreadyExists(Exception e) {
        return e instanceof FirebaseFirestoreException
                && ((FirebaseFirestoreException) e).getCode()
                == FirebaseFirestoreException.Code.ALREADY_EXISTS;
    }

    public void logIn(String email, String password, Callback<FirebaseUser> callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> callback.onSuccess(result.getUser()))
                .addOnFailureListener(callback::onError);
    }

    /** Guests get an anonymous Firebase login so the lot data rules can still require auth. */
    public void continueAsGuest(Callback<FirebaseUser> callback) {
        auth.signInAnonymously()
                .addOnSuccessListener(result -> callback.onSuccess(result.getUser()))
                .addOnFailureListener(callback::onError);
    }

    public void sendPasswordReset(String email, Callback<Void> callback) {
        auth.sendPasswordResetEmail(email)
                .addOnSuccessListener(callback::onSuccess)
                .addOnFailureListener(callback::onError);
    }

    public void signOut() {
        auth.signOut();
    }


    public static class ActiveParkingException extends Exception {

        public ActiveParkingException() {
            super("Please end your active parking sessions before deleting your account.");
        }
    }

    public Task<Void> deleteAccount(String password) {

        FirebaseUser user = auth.getCurrentUser();

        if (user == null
                || user.isAnonymous()
                || user.getEmail() == null) {

            return Tasks.forException(
                    new IllegalStateException("No registered account found")
            );
        }

        String uid = user.getUid();

        // Verify the user's identity before deleting anything.
        return user.reauthenticate(
                EmailAuthProvider.getCredential(
                        user.getEmail(),
                        password
                )

        ).onSuccessTask(unused -> {

            // Obtain current booking records from the server.
            return db.collection("bookings")
                    .whereEqualTo("userId", uid)
                    .get(Source.SERVER);

        }).onSuccessTask(bookings -> {

            List<DocumentReference> bookingRefs = new ArrayList<>();

            Timestamp now = Timestamp.now();

            for (DocumentSnapshot booking : bookings.getDocuments()) {

                Timestamp endsAt = booking.getTimestamp("endsAt");

                boolean active =
                        booking.getTimestamp("endedAt") == null
                                && endsAt != null
                                && endsAt.compareTo(now) > 0;

                if (active) {
                    return Tasks.<Void>forException(
                            new ActiveParkingException()
                    );
                }

                bookingRefs.add(booking.getReference());
            }

            // Find temporary reservations and expired occupied spots.
            return findOwnedParkingSpots(uid)
                    .onSuccessTask(spotRefs ->

                            db.collection(USERNAMES)
                                    .whereEqualTo("uid", uid)
                                    .get(Source.SERVER)

                                    .onSuccessTask(usernames -> {

                                        List<DocumentReference> usernameRefs =
                                                new ArrayList<>();

                                        for (DocumentSnapshot username :
                                                usernames.getDocuments()) {

                                            usernameRefs.add(
                                                    username.getReference()
                                            );
                                        }

                                        return deleteAccountData(
                                                uid,
                                                bookingRefs,
                                                spotRefs,
                                                usernameRefs
                                        );
                                    })
                    );

        }).onSuccessTask(unused -> {

            // Delete Firebase Authentication account only
            // after Firestore cleanup succeeds.
            return user.delete();

        });
    }


    private Task<List<DocumentReference>> findOwnedParkingSpots(
            String uid) {

        return db.collection("lots")
                .get(Source.SERVER)
                .onSuccessTask(lots -> {

                    List<Task<QuerySnapshot>> queries =
                            new ArrayList<>();

                    for (DocumentSnapshot lot : lots.getDocuments()) {

                        queries.add(
                                lot.getReference()
                                        .collection("spots")
                                        .whereEqualTo("occupiedBy", uid)
                                        .get(Source.SERVER)
                        );
                    }

                    if (queries.isEmpty()) {

                        return Tasks.forResult(
                                new ArrayList<DocumentReference>()
                        );
                    }

                    return Tasks.<QuerySnapshot>whenAllSuccess(queries)
                            .onSuccessTask(results -> {

                                List<DocumentReference> spotRefs =
                                        new ArrayList<>();

                                for (QuerySnapshot result : results) {

                                    for (DocumentSnapshot spot :
                                            result.getDocuments()) {

                                        spotRefs.add(
                                                spot.getReference()
                                        );
                                    }
                                }

                                return Tasks.forResult(spotRefs);
                            });
                });
    }


    private Task<Void> deleteAccountData(
            String uid,
            List<DocumentReference> bookingRefs,
            List<DocumentReference> spotRefs,
            List<DocumentReference> usernameRefs) {

        DocumentReference profileRef =
                db.collection(USERS).document(uid);

        return db.<Void>runTransaction(transaction -> {

            Timestamp now = Timestamp.now();

            List<DocumentReference> bookingsToDelete =
                    new ArrayList<>();

            List<DocumentReference> spotsToRelease =
                    new ArrayList<>();

            List<DocumentReference> usernamesToDelete =
                    new ArrayList<>();

            // READ PHASE:
            // All Firestore reads must happen before writes.

            DocumentSnapshot profile =
                    transaction.get(profileRef);

            for (DocumentReference ref : bookingRefs) {

                DocumentSnapshot booking =
                        transaction.get(ref);

                if (!booking.exists()) {
                    continue;
                }

                if (!uid.equals(booking.getString("userId"))) {

                    throw new IllegalStateException(
                            "Invalid booking ownership"
                    );
                }

                Timestamp endsAt =
                        booking.getTimestamp("endsAt");

                if (booking.getTimestamp("endedAt") == null
                        && (endsAt == null
                        || endsAt.compareTo(now) > 0)) {

                    try {
                        throw new ActiveParkingException();
                    } catch (ActiveParkingException e) {
                        throw new RuntimeException(e);
                    }
                }

                bookingsToDelete.add(ref);
            }

            for (DocumentReference ref : spotRefs) {

                DocumentSnapshot spot =
                        transaction.get(ref);

                if (!spot.exists()
                        || !uid.equals(
                        spot.getString("occupiedBy"))) {

                    continue;
                }

                String status =
                        spot.getString("status");

                if (Spot.STATUS_TAKEN.equals(status)) {

                    Timestamp endsAt =
                            spot.getTimestamp("sessionEndsAt");

                    if (endsAt == null
                            || endsAt.compareTo(now) > 0) {

                        try {
                            throw new ActiveParkingException();
                        } catch (ActiveParkingException e) {
                            throw new RuntimeException(e);
                        }
                    }

                    spotsToRelease.add(ref);

                } else if (Spot.STATUS_RESERVED.equals(status)) {

                    spotsToRelease.add(ref);
                }
            }

            for (DocumentReference ref : usernameRefs) {

                DocumentSnapshot username =
                        transaction.get(ref);

                if (username.exists()
                        && uid.equals(username.getString("uid"))) {

                    usernamesToDelete.add(ref);
                }
            }

            // WRITE PHASE

            // Release temporary reservations and expired spots.
            for (DocumentReference ref : spotsToRelease) {

                Map<String, Object> changes =
                        new HashMap<>();

                changes.put("status", Spot.STATUS_FREE);
                changes.put("occupiedBy", null);
                changes.put("reservedUntil", null);
                changes.put("bookingId", null);
                changes.put("sessionEndsAt", null);
                changes.put("updatedAt", FieldValue.serverTimestamp());

                transaction.update(ref, changes);
            }

            // Remove previous simulated parking payments.
            for (DocumentReference ref : bookingsToDelete) {

                transaction.delete(ref);
            }

            // Release username registrations.
            for (DocumentReference ref : usernamesToDelete) {

                transaction.delete(ref);
            }

            // Delete profile, vehicle information and profile photo.
            if (profile.exists()) {

                transaction.delete(profileRef);
            }

            return null;
        });
    }

}
