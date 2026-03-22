package com.phinmaed.uplug

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions

class ChatActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var messageEdit: EditText
    private lateinit var sendBtn: Button

    private val messages = mutableListOf<Message>()
    private lateinit var adapter: ChatAdapter
    private var listener: ListenerRegistration? = null

    private val db by lazy { FirebaseFirestore.getInstance() }

    private lateinit var threadId: String
    private lateinit var otherUid: String
    private lateinit var myUid: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)

        myUid = FirebaseAuth.getInstance().uid ?: run {
            finish()
            return
        }

        threadId = intent.getStringExtra("threadId") ?: ""
        otherUid = intent.getStringExtra("otherUid") ?: ""
        val chatUserName = intent.getStringExtra("otherUserName") ?: "Unknown"
        val chatUserProfilePic = intent.getStringExtra("otherUserPhotoUrl") ?: ""

        if (threadId.isBlank() || otherUid.isBlank()) {
            finish()
            return
        }

        val backBtn = findViewById<ImageView>(R.id.backButton)
        val headerName = findViewById<TextView>(R.id.chatUserName)
        val headerPic = findViewById<ImageView>(R.id.chatUserProfilePic)
        val headerStatus = findViewById<TextView>(R.id.chatUserStatus)
        headerStatus.text = "PHINMA User"

        recyclerView = findViewById(R.id.chatRecyclerView)
        messageEdit = findViewById(R.id.messageEdit)
        sendBtn = findViewById(R.id.sendBtn)

        backBtn.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        headerName.text = chatUserName

        Glide.with(this)
            .load(chatUserProfilePic)
            .placeholder(R.drawable.profile)
            .error(R.drawable.profile)
            .circleCrop()
            .into(headerPic)

        adapter = ChatAdapter(messages, myUid)
        adapter.setOtherUserPhoto(chatUserProfilePic)  //New line addedx
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        listenForMessages()

        sendBtn.setOnClickListener {
            val text = messageEdit.text.toString().trim()
            if (text.isNotEmpty()) {
                sendMessage(text)
                messageEdit.text.clear()
            }
        }
    }

    private fun sendMessage(text: String) {
        val threadRef = db.collection("threads").document(threadId)
        val msgRef = threadRef.collection("messages").document()
        val now = com.google.firebase.Timestamp.now()

        val msgData = hashMapOf(
            "fromUid" to myUid,
            "toUid" to otherUid,
            "text" to text,
            "createdAt" to now
        )

        // Try to create thread if it doesn't exist
        threadRef.get().addOnSuccessListener { doc ->
            if (!doc.exists()) {
                val threadData = hashMapOf(
                    "participants" to listOf(myUid, otherUid), // exactly 2 UIDs
                    "createdAt" to now,
                    "updatedAt" to now,
                    "lastMessage" to text
                )
                threadRef.set(threadData) // do not use merge()
                    .addOnSuccessListener {
                        msgRef.set(msgData)
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("ChatActivity", "Thread create failed", e)
                    }
            } else {
                // Update only allowed fields
                threadRef.update(
                    mapOf(
                        "updatedAt" to now,
                        "lastMessage" to text
                    )
                ).addOnSuccessListener {
                    msgRef.set(msgData)
                }.addOnFailureListener { e ->
                    android.util.Log.e("ChatActivity", "Thread update failed", e)
                }
            }
        }
    }
    private fun listenForMessages() {
        listener = db.collection("threads")
            .document(threadId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot == null) return@addSnapshotListener

                messages.clear()
                for (doc in snapshot.documents) {
                    doc.toObject(Message::class.java)?.let { messages.add(it) }
                }

                adapter.notifyDataSetChanged()
                if (messages.isNotEmpty()) {
                    recyclerView.scrollToPosition(messages.size - 1)
                }
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        listener?.remove()
    }
}