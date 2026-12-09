package local.animeseven.sync.firebase

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException

private const val TAG = "GoogleSignIn"

/** Cheap check: Credential Manager's Google path needs Google Play services (gms) installed. */
fun hasPlayServices(context: Context): Boolean =
    try { context.packageManager.getPackageInfo("com.google.android.gms", 0); true }
    catch (_: Exception) { false }

/** Google ID token for FirebaseAuth signInWithIdp; null = cancelled / no account / no Play services. */
suspend fun googleIdTokenViaCredentialManager(activity: Activity, webClientId: String): String? {
    if (!hasPlayServices(activity)) return null
    val option = GetGoogleIdOption.Builder()
        .setServerClientId(webClientId)
        .setFilterByAuthorizedAccounts(false)
        .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    return try {
        val cred = CredentialManager.create(activity).getCredential(activity, request).credential
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Log.i(TAG, "got google id token (len ${token.length})")
        token
    } catch (_: GetCredentialCancellationException) { null }
    catch (_: NoCredentialException) { null }
    catch (e: GetCredentialException) { Log.w(TAG, "credential manager failed: ${e.type}"); null }
    catch (e: GoogleIdTokenParsingException) { Log.w(TAG, "bad google id token response"); null }
}
