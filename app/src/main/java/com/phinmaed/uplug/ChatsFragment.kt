package com.phinmaed.uplug

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.bumptech.glide.Glide
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatsFragment : Fragment() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: PeopleAdapter
    private lateinit var searchBar: EditText
    private lateinit var emptyChatsText: TextView
    private lateinit var profileImage: ImageView
    private lateinit var swipeRefresh: SwipeRefreshLayout // ADDED

    private val allPeople = mutableListOf<PersonItem>()
    private val filteredPeople = mutableListOf<PersonItem>()

    private val db by lazy { FirebaseFirestore.getInstance() }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_chats, container, false)

        recyclerView = view.findViewById(R.id.contactsRecyclerView)
        searchBar = view.findViewById(R.id.searchBar)
        emptyChatsText = view.findViewById(R.id.emptyChatsText)
        profileImage = view.findViewById(R.id.profileImage)
        swipeRefresh = view.findViewById(R.id.swipeRefresh) // INITIALIZED

        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        adapter = PeopleAdapter(filteredPeople) { p -> openChat(p) }
        recyclerView.adapter = adapter

        loadMyProfilePic()
        loadPeopleWithThreads()
        setupSearch()

        // ENABLE PULL TO REFRESH
        swipeRefresh.setOnRefreshListener {
            loadPeopleWithThreads()
        }

        return view
    }

    override fun onResume() {
        super.onResume()
        //AUTO-RELOAD WHEN TAB BECOMES VISIBLE
        swipeRefresh.isRefreshing = true
        loadPeopleWithThreads()
    }

    private fun loadMyProfilePic() {
        val myUid = FirebaseAuth.getInstance().uid ?: return

        db.collection("publicProfiles").document(myUid).get()
            .addOnSuccessListener { doc ->
                val photoUrl = doc.getString("photoURL") ?: ""

                Glide.with(requireContext())
                    .load(photoUrl)
                    .placeholder(R.drawable.profile)
                    .error(R.drawable.profile)
                    .circleCrop()
                    .into(profileImage)
            }
    }

    private fun loadPeopleWithThreads() {
        val myUid = FirebaseAuth.getInstance().uid ?: return

        db.collection("threads")
            .whereArrayContains("participants", myUid)
            .get()
            .addOnSuccessListener { threadSnap ->
                val threadItems = mutableListOf<ThreadTemp>()

                for (doc in threadSnap.documents) {
                    val participants = doc.get("participants") as? List<*>
                    val lastMessage = doc.getString("lastMessage") ?: ""
                    val updatedAt = doc.getTimestamp("updatedAt")

                    if (participants != null) {
                        val otherUid = participants
                            .mapNotNull { it as? String }
                            .firstOrNull { it != myUid }

                        if (!otherUid.isNullOrBlank()) {
                            threadItems.add(
                                ThreadTemp(
                                    threadId = doc.id,
                                    otherUid = otherUid,
                                    lastMessage = lastMessage,
                                    updatedAt = updatedAt
                                )
                            )
                        }
                    }
                }

                if (threadItems.isEmpty()) {
                    allPeople.clear()
                    filteredPeople.clear()
                    adapter.notifyDataSetChanged()
                    updateEmptyState()
                    swipeRefresh.isRefreshing = false // STOP SPINNER
                    return@addOnSuccessListener
                }

                loadProfilesFromThreads(threadItems)
            }
            .addOnFailureListener {
                swipeRefresh.isRefreshing = false
            }
    }

    private fun loadProfilesFromThreads(threadItems: List<ThreadTemp>) {
        val tasks = threadItems.map { item ->
            db.collection("publicProfiles").document(item.otherUid).get()
        }

        Tasks.whenAllComplete(tasks)
            .addOnSuccessListener { results ->
                allPeople.clear()

                for (i in results.indices) {
                    val task = results[i]
                    val thread = threadItems[i]

                    if (task.isSuccessful) {
                        val doc = task.result as? DocumentSnapshot
                        if (doc != null && doc.exists()) {
                            val displayName = doc.getString("displayName") ?: "Unknown"
                            val photoURL = doc.getString("photoURL") ?: ""

                            allPeople.add(
                                PersonItem(
                                    uid = thread.otherUid,
                                    displayName = displayName,
                                    photoURL = photoURL,
                                    lastMessage = thread.lastMessage,
                                    updatedAt = thread.updatedAt,
                                    threadId = thread.threadId
                                )
                            )
                        }
                    }
                }

                allPeople.sortByDescending { it.updatedAt?.seconds ?: 0L }

                filteredPeople.clear()
                filteredPeople.addAll(allPeople)
                adapter.notifyDataSetChanged()
                updateEmptyState()
                swipeRefresh.isRefreshing = false // STOP SPINNER
            }
            .addOnFailureListener {
                swipeRefresh.isRefreshing = false
            }
    }

    private fun setupSearch() {
        searchBar.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                filterChats(s?.toString().orEmpty())
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun filterChats(query: String) {
        val q = query.trim().lowercase()

        filteredPeople.clear()

        if (q.isBlank()) {
            filteredPeople.addAll(allPeople)
        } else {
            filteredPeople.addAll(
                allPeople.filter {
                    it.displayName.lowercase().contains(q) ||
                            it.lastMessage.lowercase().contains(q)
                }
            )
        }

        adapter.notifyDataSetChanged()
        updateEmptyState()
    }

    private fun updateEmptyState() {
        emptyChatsText.visibility = if (filteredPeople.isEmpty()) View.VISIBLE else View.GONE
        recyclerView.visibility = if (filteredPeople.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun openChat(p: PersonItem) {
        val intent = Intent(requireContext(), ChatActivity::class.java).apply {
            putExtra("threadId", p.threadId)
            putExtra("otherUid", p.uid)
            putExtra("otherUserName", p.displayName)
            putExtra("otherUserPhotoUrl", p.photoURL)
        }
        startActivity(intent)
    }

    data class ThreadTemp(
        val threadId: String,
        val otherUid: String,
        val lastMessage: String,
        val updatedAt: Timestamp?
    )

    data class PersonItem(
        val uid: String,
        val displayName: String,
        val photoURL: String,
        val lastMessage: String,
        val updatedAt: Timestamp?,
        val threadId: String
    )

    class PeopleAdapter(
        private val items: List<PersonItem>,
        private val onClick: (PersonItem) -> Unit
    ) : RecyclerView.Adapter<PeopleAdapter.VH>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_chat_preview, parent, false)
            return VH(view)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]

            holder.chatName.text = item.displayName
            holder.chatLastMessage.text =
                if (item.lastMessage.isBlank()) "Start a conversation" else item.lastMessage
            holder.chatTime.text = formatInboxTime(item.updatedAt)

            Glide.with(holder.itemView.context)
                .load(item.photoURL)
                .placeholder(R.drawable.profile)
                .error(R.drawable.profile)
                .circleCrop()
                .into(holder.chatAvatar)

            holder.itemView.setOnClickListener { onClick(item) }
        }

        override fun getItemCount(): Int = items.size

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val chatAvatar: ImageView = view.findViewById(R.id.chatAvatar)
            val chatName: TextView = view.findViewById(R.id.chatName)
            val chatLastMessage: TextView = view.findViewById(R.id.chatLastMessage)
            val chatTime: TextView = view.findViewById(R.id.chatTime)
        }

        private fun formatInboxTime(timestamp: Timestamp?): String {
            if (timestamp == null) return ""

            val date = timestamp.toDate()
            val now = Date()
            val diff = now.time - date.time

            val minutes = diff / (1000 * 60)
            val hours = diff / (1000 * 60 * 60)
            val days = diff / (1000 * 60 * 60 * 24)

            return when {
                minutes < 1 -> "Now"
                minutes < 60 -> "${minutes}m"
                hours < 24 -> "${hours}h"
                days == 1L -> "Yesterday"
                days < 7 -> "${days}d"
                else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(date)
            }
        }
    }
}