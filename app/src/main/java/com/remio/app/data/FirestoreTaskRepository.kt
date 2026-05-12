package com.remio.app.data

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * All Firestore task operations live here.
 *
 * Firestore path: users/{uid}/tasks/{taskId}
 *
 * Presentation idea:
 *   "Each user has their own sub-collection in Firestore.
 *    We read and write documents there. Firestore syncs in real-time."
 */
object FirestoreTaskRepository {

    // Lazy so Firestore.getInstance() only runs after FirebaseApp is initialised.
    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    // -------------------------------------------------------------------------
    // Helper: returns the reference to users/{uid}/tasks
    // -------------------------------------------------------------------------
    private fun tasksRef(uid: String) =
        db.collection("users").document(uid).collection("tasks")

    // -------------------------------------------------------------------------
    // Save a new task to Firestore.
    // Called when the user presses "create" in AddTaskDialog.
    // -------------------------------------------------------------------------
    suspend fun addTask(uid: String, task: FirestoreTask) {
        // document(task.id) gives the document a fixed id we choose (a UUID).
        tasksRef(uid).document(task.id).set(task.toMap()).await()
    }

    // -------------------------------------------------------------------------
    // Toggle isCompleted for an existing task.
    // We only update the one field — the rest stays the same.
    // -------------------------------------------------------------------------
    suspend fun toggleCompleted(uid: String, taskId: String, currentValue: Boolean) {
        tasksRef(uid).document(taskId)
            .update("isCompleted", !currentValue)
            .await()
    }

    // -------------------------------------------------------------------------
    // Delete one task document from Firestore.
    // Used for removing completed tasks the user no longer needs.
    // -------------------------------------------------------------------------
    suspend fun deleteTask(uid: String, taskId: String) {
        tasksRef(uid).document(taskId).delete().await()
    }

    // -------------------------------------------------------------------------
    // Observe all tasks for this user as a real-time Flow.
    // Compose collects this Flow; the UI updates automatically when Firestore changes.
    // -------------------------------------------------------------------------
    fun observeTasks(uid: String): Flow<List<FirestoreTask>> = callbackFlow {
        var registration: ListenerRegistration? = null
        registration = tasksRef(uid)
            .orderBy("createdAt", Query.Direction.DESCENDING) // newest first
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) {
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                // Convert each Firestore document into our FirestoreTask data class.
                val list = snapshot.documents.mapNotNull { it.toFirestoreTask() }
                trySend(list)
            }
        // When the Flow is cancelled (screen leaves composition), remove the listener.
        awaitClose { registration?.remove() }
    }
}

// =============================================================================
// Data model — matches the Firestore document fields exactly
// =============================================================================

/**
 * One task document stored in Firestore.
 *
 * Fields:
 *   id          – unique string (UUID), same as the document id
 *   title       – task name the user typed
 *   description – optional detail text
 *   date        – "dd/MM/yyyy" string chosen from DatePicker
 *   time        – "h:mm AM/PM" string chosen from TimePicker
 *   isCompleted – true when the user marks it done
 *   createdAt   – Unix timestamp (ms) used for ordering
 */
data class FirestoreTask(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val date: String = "",
    val time: String = "",
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    /** Converts to a plain Map so Firestore can store it. */
    fun toMap(): Map<String, Any> = mapOf(
        "id"          to id,
        "title"       to title,
        "description" to description,
        "date"        to date,
        "time"        to time,
        "isCompleted" to isCompleted,
        "createdAt"   to createdAt
    )
}

/** Converts a Firestore document snapshot back into a [FirestoreTask]. */
private fun com.google.firebase.firestore.DocumentSnapshot.toFirestoreTask(): FirestoreTask? {
    return try {
        FirestoreTask(
            id          = getString("id") ?: id,
            title       = getString("title") ?: "",
            description = getString("description") ?: "",
            date        = getString("date") ?: "",
            time        = getString("time") ?: "",
            isCompleted = getBoolean("isCompleted") ?: false,
            createdAt   = getLong("createdAt") ?: 0L
        )
    } catch (_: Throwable) {
        null // skip any malformed document
    }
}
