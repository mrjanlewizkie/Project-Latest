package com.phinmaed.uplug

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.bumptech.glide.Glide
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class ProfileFragment : Fragment(R.layout.fragment_profile) {

    private lateinit var googleSignInClient: GoogleSignInClient

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val user = FirebaseAuth.getInstance().currentUser ?: return
        val uid = user.uid

        val nameTv = view.findViewById<TextView>(R.id.nameTv)
        val usernameTv = view.findViewById<TextView>(R.id.usernameTv)
        val bioTv = view.findViewById<TextView>(R.id.bioTv)
        val profileImg = view.findViewById<ImageView>(R.id.profilePreview)
        val menuBtn = view.findViewById<Button>(R.id.profileMenuBtn)

//        val accNumTv = view.findViewById<TextView>(R.id.detail_acNum)
        val emailTv = view.findViewById<TextView>(R.id.detail_email)
        val departmentTv = view.findViewById<TextView>(R.id.detail_department)

        // Google sign-out client
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(requireContext(), gso)

        menuBtn.setOnClickListener { showPopupMenu(menuBtn) }

        FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .get()
            .addOnSuccessListener { doc ->

                // Web schema fields
                val displayName = doc.getString("displayName") ?: "Unknown"
                val photo = doc.getString("photo") ?: ""
                val deptWall = doc.getString("deptWall") ?: ""
                val deptName = doc.getString("deptName") ?: ""
                val email = doc.getString("email") ?: (user.email ?: "")

                // Optional / legacy fields (might not exist)
                val bio = doc.getString("bio") ?: "No bio yet."
//                val accNum = doc.getString("accountNumber") ?: "WIP"

                nameTv.text = displayName

                // usernameTv becomes @deptWall (your request)
                usernameTv.text = if (deptWall.isNotBlank()) "@$deptWall" else "@no-dept"

                bioTv.text = bio
//                accNumTv.text = accNum
                emailTv.text = email

                // department text becomes deptName (more human readable)
                departmentTv.text = if (deptName.isNotBlank()) deptName else "Not set"

                // Profile image
                if (photo.isNotBlank()) {
                    Glide.with(this)
                        .load(photo)
                        .circleCrop()
                        .into(profileImg)
                } else {
                    // Optional: fallback to Google account photo if Firestore photo is empty
                    user.photoUrl?.let { uri ->
                        Glide.with(this)
                            .load(uri)
                            .circleCrop()
                            .into(profileImg)
                    }
                }
            }
            .addOnFailureListener { e ->
                toast("Failed to load profile: ${e.message}")
            }
    }

    private fun showPopupMenu(anchor: Button) {
        val popup = PopupMenu(requireContext(), anchor)
        popup.menuInflater.inflate(R.menu.profile_settings_menu, popup.menu)

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.edit_personal -> { toast("Edit personal clicked"); true }
                R.id.edit_bio -> { toast("Edit bio clicked"); true }
                R.id.delete_account -> { toast("Delete account clicked"); true }
                R.id.logout -> { showLogoutDialog(); true }
                else -> false
            }
        }
        popup.show()
    }

    private fun showLogoutDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("Logout")
            .setMessage("Are you sure you want to logout?")
            .setPositiveButton("Yes") { _, _ -> logout() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun logout() {
        FirebaseAuth.getInstance().signOut()
        googleSignInClient.signOut().addOnCompleteListener {
            val intent = Intent(requireActivity(), LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            requireActivity().finish()
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
    }
}