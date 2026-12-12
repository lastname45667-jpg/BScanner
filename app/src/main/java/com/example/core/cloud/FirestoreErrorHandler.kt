package com.example.core.cloud

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException

enum class OperationType {
    CREATE, UPDATE, DELETE, LIST, GET
}

fun handleFirestoreError(
    exception: Exception,
    operationType: OperationType,
    path: String
) {
    val auth = Firebase.auth
    val user = auth.currentUser
    val code = (exception as? FirebaseFirestoreException)?.code
    val summary = buildString {
        append("Firestore $operationType failed at '$path' ")
        append("[code=${code ?: exception::class.simpleName}, ")
        append("uid=${user?.uid ?: "unauthenticated"}]: ")
        append(exception.localizedMessage ?: exception.message)
    }
    Log.e("FirestoreError", summary, exception)
}
