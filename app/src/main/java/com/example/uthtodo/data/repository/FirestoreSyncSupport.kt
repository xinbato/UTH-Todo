package com.example.uthtodo.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Shared helpers for Room offline-first streams and Firestore background sync.
 */
internal object FirestoreSyncSupport {

    private const val SYNC_TIMEOUT_MS = 15_000L

    fun isNetworkAvailable(context: Context?): Boolean {
        if (context == null) return true
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: SecurityException) {
            true
        }
    }

    fun observeNetworkAvailable(context: Context): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            close()
            return@callbackFlow
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(isNetworkAvailable(context))
            }
        }
        val registered = try {
            cm.registerDefaultNetworkCallback(callback)
            true
        } catch (_: SecurityException) {
            false
        }
        awaitClose {
            if (registered) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    fun <T> offlineFirstFlow(
        localFlow: Flow<List<T>>,
        userId: String,
        context: Context?,
        firebaseAuth: FirebaseAuth?,
        query: Query?,
        onRemoteSnapshot: suspend (QuerySnapshot) -> Unit,
        onSyncPending: suspend () -> Unit
    ): Flow<List<T>> = channelFlow {
        launch {
            localFlow.collect { send(it) }
        }
        if (query != null && firebaseAuth?.currentUser?.uid == userId) {
            launch { onSyncPending() }
            if (context != null) {
                launch {
                    observeNetworkAvailable(context).collect { available ->
                        if (available) onSyncPending()
                    }
                }
            }
            val subscription = query.addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                launch { onRemoteSnapshot(snapshot) }
            }
            awaitClose { subscription.remove() }
        }
    }

    suspend fun upsertDocument(
        docRef: DocumentReference,
        mutableFields: Map<String, Any?>,
        fullDocument: Any
    ) {
        try {
            // Update mutable fields first so immutable server timestamps keep exact nanosecond precision.
            withTimeout(SYNC_TIMEOUT_MS) {
                docRef.update(mutableFields).await()
            }
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                withTimeout(SYNC_TIMEOUT_MS) {
                    docRef.set(fullDocument).await()
                }
            } else {
                throw e
            }
        }
    }

    suspend fun deleteDocument(docRef: DocumentReference) {
        withTimeout(SYNC_TIMEOUT_MS) {
            docRef.delete().await()
        }
    }

    suspend fun <E> syncPendingItems(
        mutex: Mutex,
        userId: String,
        context: Context?,
        firebaseAuth: FirebaseAuth?,
        fetchPending: suspend (String) -> List<E>,
        isPendingDelete: (E) -> Boolean,
        pushUpsert: suspend (E) -> Unit,
        markSynced: suspend (E) -> Unit,
        pushDelete: suspend (E) -> Unit,
        purgeDeleted: suspend (E) -> Unit
    ) {
        if (firebaseAuth?.currentUser?.uid != userId) return
        if (!isNetworkAvailable(context)) return
        mutex.withLock {
            if (firebaseAuth.currentUser?.uid != userId) return
            val pending = fetchPending(userId)
            for (item in pending) {
                if (!isNetworkAvailable(context)) break
                try {
                    if (isPendingDelete(item)) {
                        pushDelete(item)
                        purgeDeleted(item)
                    } else {
                        pushUpsert(item)
                        markSynced(item)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep pending status in Room and retry on next sync trigger.
                }
            }
        }
    }
}
