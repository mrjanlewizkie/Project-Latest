package com.phinmaed.uplug

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var googleClient: GoogleSignInClient
    private val db by lazy { FirebaseFirestore.getInstance() }

    private val googleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                val token = account.idToken
                if (token.isNullOrEmpty()) {
                    toast("Google sign-in failed: missing token")
                    return@registerForActivityResult
                }
                firebaseAuthWithGoogle(token)
            } catch (e: ApiException) {
                toast("Google sign-in failed: ${e.statusCode}")
                Log.e("LoginActivity", "Google sign-in ApiException", e)
            } catch (e: Exception) {
                toast("Google sign-in failed: ${e.message}")
                Log.e("LoginActivity", "Google sign-in Exception", e)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        auth = FirebaseAuth.getInstance()

        auth.currentUser?.let { u ->
            routeUser(u.uid, u.email)
            return
        }

        setContentView(R.layout.activity_login)

        //Comes from the NEW project's google-services.json
        val webClientId = getString(R.string.default_web_client_id)

        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()

        googleClient = GoogleSignIn.getClient(this, gso)

        findViewById<MaterialButton>(R.id.googleBtn).setOnClickListener {
            googleLauncher.launch(googleClient.signInIntent)
        }
    }

    private fun firebaseAuthWithGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)

        auth.signInWithCredential(credential)
            .addOnSuccessListener { result ->
                val user = result.user
                if (user == null) {
                    toast("Auth failed: user is null")
                    return@addOnSuccessListener
                }

                val email = user.email ?: ""
                if (!email.endsWith("@phinmaed.com", ignoreCase = true)) {
                    forceSignOut("Please use your PHINMAED account.")
                    return@addOnSuccessListener
                }

                // 1) Ensure /users/{uid} exists and matches your WEB schema
                upsertUserDoc(user.uid, email, user.displayName ?: "")

            }
            .addOnFailureListener { e ->
                toast("Auth failed: ${e.message}")
                Log.e("LoginActivity", "Firebase auth failed", e)
            }
    }

    private fun upsertUserDoc(uid: String, email: String, displayName: String) {
        val userRef = db.collection("users").document(uid)

        userRef.get().addOnSuccessListener { doc ->
            val data = hashMapOf<String, Any>(
                "email" to email,
                "displayName" to displayName,
                "updatedAt" to FieldValue.serverTimestamp()
            )

            // Only set these ONCE on first creation
            if (!doc.exists()) {
                data["role"] = "student"
                data["createdAt"] = FieldValue.serverTimestamp()
                // IMPORTANT: do NOT set deptWall/deptName here at all
            }

            userRef.set(data, SetOptions.merge())
                .addOnSuccessListener {
                    upsertPublicProfile(uid, displayName)
                    routeUser(uid, email)
                }
                .addOnFailureListener { e ->
                    toast("User setup failed: ${e.message}")
                    Log.e("LoginActivity", "Upsert /users failed", e)
                }
        }.addOnFailureListener { e ->
            toast("User read failed: ${e.message}")
            Log.e("LoginActivity", "Read /users failed", e)
        }
    }

    private fun upsertPublicProfile(uid: String, displayName: String) {
        val profileRef = db.collection("publicProfiles").document(uid)
        val data = hashMapOf(
            "displayName" to displayName,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        profileRef.set(data, SetOptions.merge())
            .addOnFailureListener { e ->
                // Don't block login if this fails, but log it
                Log.e("LoginActivity", "Upsert /publicProfiles failed", e)
            }
    }

    private fun routeUser(uid: String, email: String?) {
        if (email.isNullOrEmpty() || !email.endsWith("@phinmaed.com", ignoreCase = true)) {
            forceSignOut("Please sign in using your PHINMAED account.")
            return
        }

        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .get()
            .addOnSuccessListener { doc ->
                val deptWall = doc.getString("deptWall") ?: ""
                val next = if (deptWall.isBlank()) {
                    DepartmentSetupActivity::class.java
                } else {
                    MainActivity::class.java
                }
                startActivity(Intent(this, next))
                finish()
            }
            .addOnFailureListener {
                //fallback: if read fails, force dept setup
                startActivity(Intent(this, DepartmentSetupActivity::class.java))
                finish()
            }
    }

    private fun forceSignOut(message: String) {
        auth.signOut()
        googleClient.revokeAccess().addOnCompleteListener {
            toast(message)
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }
}