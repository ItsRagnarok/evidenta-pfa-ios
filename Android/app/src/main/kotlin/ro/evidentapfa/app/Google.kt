package ro.evidentapfa.app

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** Fereastra Google de alegere a contului. Întoarce adresa și biletul semnat de Google, pe care îl verifică serverul nostru. */
object IntrareGoogle {
    val pornita = BuildConfig.GOOGLE_CLIENT.isNotEmpty()
    /** null dacă omul a închis fereastra. */
    suspend fun cere(c: Context): Pair<String, String>? {
        val a = c.activitate() ?: throw EroareCuMesaj("Deschide din nou aplicația și încearcă iar.")
        return try {
            val r = CredentialManager.create(a).getCredential(a, GetCredentialRequest(listOf(GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_CLIENT).build()))).credential
            if (r !is CustomCredential || r.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) throw EroareCuMesaj("Google a trimis un răspuns neașteptat. Încearcă din nou.")
            GoogleIdTokenCredential.createFrom(r.data).let { it.id to it.idToken }
        } catch (_: GetCredentialCancellationException) { null
        } catch (_: NoCredentialException) { throw EroareCuMesaj("Telefonul nu are un cont Google. Adaugă unul din Setările telefonului și încearcă din nou.")
        } catch (e: GetCredentialException) { android.util.Log.w("TinCont", "intrarea cu Google", e); throw EroareCuMesaj("Google nu a răspuns. Verifică internetul și serviciile Google Play, apoi încearcă din nou.") }
    }
    suspend fun uita(c: Context) { if (pornita) try { CredentialManager.create(c).clearCredentialState(ClearCredentialStateRequest()) } catch (_: Exception) { } }
}
