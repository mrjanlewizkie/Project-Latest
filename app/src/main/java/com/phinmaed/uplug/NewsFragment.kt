package com.phinmaed.uplug

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.cardview.widget.CardView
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
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.Locale

class NewsFragment : Fragment() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private lateinit var newsRecycler: RecyclerView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var emptyStateText: TextView
    private lateinit var filterOfficial: TextView
    private lateinit var filterDepartment: TextView
    private lateinit var newsProfileImage: ImageView

    // --- Create Post & Filter ---
    private lateinit var btnCreatePost: TextView
    private lateinit var btnFilter: ImageView
    private lateinit var createPostCard: CardView
    private lateinit var btnWallOfficial: TextView
    private lateinit var btnWallDepartment: TextView

    private var departmentWall: String = ""
    private var currentFilter: String = "official"

    private val items = mutableListOf<NewsListItem>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_news, container, false)

        newsRecycler = view.findViewById(R.id.newsRecycler)
        swipeRefresh = view.findViewById(R.id.swipeRefresh)
        emptyStateText = view.findViewById(R.id.emptyStateText)
        filterOfficial = view.findViewById(R.id.filterOfficial)
        filterDepartment = view.findViewById(R.id.filterDepartment)
        newsProfileImage = view.findViewById(R.id.newsProfileImage)

        // --- Create Post & Filter ---
        btnCreatePost = view.findViewById(R.id.btnCreatePost)
        btnFilter = view.findViewById(R.id.btnFilter)
        createPostCard = view.findViewById(R.id.createPostCard)
        btnWallOfficial = view.findViewById(R.id.btnWallOfficial)
        btnWallDepartment = view.findViewById(R.id.btnWallDepartment)

        // --- Load signed-in user's Google profile photo ---
        auth.currentUser?.photoUrl?.let { uri ->
            Glide.with(requireContext())
                .load(uri)
                .placeholder(R.drawable.profile)
                .error(R.drawable.profile)
                .circleCrop()
                .into(newsProfileImage)
        }

        newsRecycler.layoutManager = LinearLayoutManager(requireContext())

        filterOfficial.setOnClickListener {
            currentFilter = "official"
            updateFilterUi()
            resetCreatePostChip()
            loadPosts()
        }

        filterDepartment.setOnClickListener {
            currentFilter = "department"
            updateFilterUi()
            resetCreatePostChip()
            loadPosts()
        }

        swipeRefresh.setOnRefreshListener {
            loadPosts()
        }

        btnCreatePost.setOnClickListener {
            setChipState(filterOfficial, false)
            setChipState(filterDepartment, false)
            setChipState(btnCreatePost, true)
            createPostCard.visibility = View.VISIBLE
            swipeRefresh.visibility = View.GONE
        }

        //Wall selection buttons
        btnWallOfficial.setOnClickListener {
            setChipState(btnWallOfficial, true)
            setChipState(btnWallDepartment, false)
        }

        btnWallDepartment.setOnClickListener {
            setChipState(btnWallDepartment, true)
            setChipState(btnWallOfficial, false)
        }

        //Filter
        btnFilter.setOnClickListener {
            val popup = PopupMenu(requireContext(), btnFilter)
            popup.menu.add(0, 0, 0, "Last 3 days")
            popup.menu.add(0, 1, 1, "Last 5 days")
            popup.menu.add(0, 2, 2, "Last 7 days")
            popup.menu.add(0, 3, 3, "All time")
            popup.setOnMenuItemClickListener { item ->
                // UI only for now — no DB connection yet
                true
            }
            popup.show()
        }

        updateFilterUi()
        loadUserDepartment()

        return view
    }

    private fun setChipState(chip: TextView, selected: Boolean) {
        chip.setBackgroundResource(if (selected) R.drawable.filter_chip_selected else R.drawable.filter_chip_unselected)
        chip.setTextColor(if (selected) Color.WHITE else Color.parseColor("#333333"))
    }

    private fun resetCreatePostChip() {
        setChipState(btnCreatePost, false)
        createPostCard.visibility = View.GONE
        swipeRefresh.visibility = View.VISIBLE
    }

    private fun updateFilterUi() {
        setChipState(filterOfficial, currentFilter == "official")
        setChipState(filterDepartment, currentFilter == "department")
    }

    private fun loadUserDepartment() {
        val uid = auth.currentUser?.uid ?: return

        db.collection("users")
            .document(uid)
            .get()
            .addOnSuccessListener { doc ->
                departmentWall = doc.getString("deptWall") ?: ""
                loadPosts()
            }
            .addOnFailureListener {
                swipeRefresh.isRefreshing = false
            }
    }

    private fun loadPosts() {
        val wall = if (currentFilter == "official") "official" else departmentWall

        if (wall.isBlank()) {
            items.clear()
            renderItems()
            return
        }

        swipeRefresh.isRefreshing = true

        db.collection("posts")
            .whereEqualTo("wall", wall)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { snap ->
                val posts = snap.documents.mapNotNull { it.toPost() }
                attachAuthorProfilePhotos(posts) { hydratedPosts ->
                    buildMonthGroupedItems(hydratedPosts)
                    renderItems()
                    swipeRefresh.isRefreshing = false
                }
            }
            .addOnFailureListener {
                swipeRefresh.isRefreshing = false
                items.clear()
                renderItems()
            }
    }

    private fun buildMonthGroupedItems(posts: List<Post>) {
        items.clear()

        var lastMonthKey: String? = null
        val headerFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())

        for (post in posts) {
            val createdAt = post.createdAt?.toDate()
            val monthKey = if (createdAt != null) headerFormat.format(createdAt) else "Unknown"

            if (monthKey != lastMonthKey) {
                items.add(NewsListItem.MonthHeader(monthKey))
                lastMonthKey = monthKey
            }

            items.add(NewsListItem.PostRow(post))
        }
    }

    private fun renderItems() {
        newsRecycler.adapter = NewsAdapter(
            items = items,
            onPostClick = { post -> openFullPost(post) },
            onAuthorClick = { post -> showPublicProfileDialog(post) }
        )

        val hasItems = items.isNotEmpty()
        newsRecycler.visibility = if (hasItems) View.VISIBLE else View.GONE
        emptyStateText.visibility = if (hasItems) View.GONE else View.VISIBLE
    }

    private fun attachAuthorProfilePhotos(posts: List<Post>, onDone: (List<Post>) -> Unit) {
        val uniqueUids = posts.mapNotNull { it.authorUid.takeIf { uid -> uid.isNotBlank() } }.distinct()

        if (uniqueUids.isEmpty()) {
            onDone(posts)
            return
        }

        val tasks = uniqueUids.map { uid ->
            db.collection("publicProfiles").document(uid).get()
        }

        Tasks.whenAllComplete(tasks)
            .addOnSuccessListener { results ->
                val photoMap = mutableMapOf<String, String>()

                for (i in results.indices) {
                    val task = results[i]
                    val uid = uniqueUids[i]

                    if (task.isSuccessful) {
                        val doc = task.result as? DocumentSnapshot
                        if (doc != null && doc.exists()) {
                            photoMap[uid] = doc.getString("photoURL") ?: ""
                        }
                    }
                }

                val updated = posts.map { post ->
                    post.copy(photoUrl = photoMap[post.authorUid] ?: "")
                }

                onDone(updated)
            }
            .addOnFailureListener {
                onDone(posts)
            }
    }

    private fun DocumentSnapshot.toPost(): Post? {
        return toObject(Post::class.java)?.copy(id = id)
    }

    private fun openFullPost(post: Post) {
        val dialog = Dialog(requireContext())
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val view = layoutInflater.inflate(R.layout.home_post_item, null)
        val holder = PostAdapter.PostViewHolder(view)

        holder.userName.text = post.authorName
        holder.postWall.text = post.wall.uppercase()
        holder.postTitle.text = post.title
        holder.postContent.text = post.content
        holder.postTime.text = formatTime(post.createdAt)

        Glide.with(requireContext())
            .load(post.photoUrl)
            .placeholder(R.drawable.profile)
            .error(R.drawable.profile)
            .circleCrop()
            .into(holder.userProfilePic)

        when (post.wall.lowercase()) {
            "official" -> holder.wallIcon.setImageResource(R.drawable.cite)
            "cite" -> holder.wallIcon.setImageResource(R.drawable.cite)
            else -> holder.wallIcon.setImageResource(R.drawable.profile)
        }

        holder.authorClickableArea.setOnClickListener {
            dialog.dismiss()
            showPublicProfileDialog(post)
        }

        dialog.setContentView(view)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()

        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun showPublicProfileDialog(post: Post) {
        val dialog = Dialog(requireContext())
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_public_profile)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val profileImage = dialog.findViewById<ImageView>(R.id.dialogProfileImage)
        val profileName = dialog.findViewById<TextView>(R.id.dialogProfileName)
        val profileSubtitle = dialog.findViewById<TextView>(R.id.dialogProfileSubtitle)
        val btnMessage = dialog.findViewById<TextView>(R.id.btnMessage)
        val btnClose = dialog.findViewById<TextView>(R.id.btnClose)

        profileName.text = post.authorName
        profileSubtitle.text = "PHINMA User"

        Glide.with(requireContext())
            .load(post.photoUrl)
            .placeholder(R.drawable.profile)
            .error(R.drawable.profile)
            .circleCrop()
            .into(profileImage)

        btnClose.setOnClickListener {
            dialog.dismiss()
        }

        btnMessage.setOnClickListener {
            dialog.dismiss()
            createOrOpenThread(post)
        }

        dialog.show()

        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.9).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun createOrOpenThread(post: Post) {
        val myUid = auth.currentUser?.uid
        val otherUid = post.authorUid

        if (myUid.isNullOrBlank() || otherUid.isBlank() || myUid == otherUid) return

        val threadId = buildThreadId(myUid, otherUid)

        val intent = Intent(requireContext(), ChatActivity::class.java).apply {
            putExtra("threadId", threadId)
            putExtra("otherUid", otherUid)
            putExtra("otherUserName", post.authorName)
            putExtra("otherUserPhotoUrl", post.photoUrl)
        }
        startActivity(intent)
    }

    private fun buildThreadId(uid1: String, uid2: String): String {
        return if (uid1 < uid2) "${uid1}_${uid2}" else "${uid2}_${uid1}"
    }

    private fun formatTime(timestamp: Timestamp?): String {
        if (timestamp == null) return ""

        val now = System.currentTimeMillis()
        val postTime = timestamp.toDate().time
        val diff = now - postTime

        val seconds = diff / 1000
        val minutes = seconds / 60
        val hours = minutes / 60
        val days = hours / 24

        return when {
            seconds < 60 -> "${seconds}s"
            minutes < 60 -> "${minutes}m"
            hours < 24 -> "${hours}h"
            days == 1L -> "Yesterday"
            days < 7 -> "${days}d"
            else -> {
                val sdf = SimpleDateFormat("MMM d", Locale.getDefault())
                sdf.format(timestamp.toDate())
            }
        }
    }
}