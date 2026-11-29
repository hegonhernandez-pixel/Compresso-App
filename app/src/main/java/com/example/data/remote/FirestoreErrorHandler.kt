package com.example.data.remote

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?
): String {
    val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val payload = JSONObject().apply {
        put("error", error.localizedMessage ?: error.toString())
        put("operationType", operationType.name.lowercase())
        put("path", path ?: "")
        put(
            "authInfo",
            JSONObject().apply {
                put("userId", currentUser?.uid ?: "")
                put("providerCount", currentUser?.providerData?.size ?: 0)
            }
        )
    }
    Log.e("FirestoreError", "Firestore Error: $payload", error)
    return error.localizedMessage ?: "No se pudo sincronizar con la nube en este momento."
}
