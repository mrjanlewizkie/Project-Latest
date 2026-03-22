package com.phinmaed.uplug

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.Locale

class HomeFragment : Fragment() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private lateinit var pinnedPager: ViewPager2
    private lateinit var pinnedProgress: ProgressBar
    private lateinit var latestRecycler: RecyclerView
    private lateinit var messagesRecycler: RecyclerView

    private lateinit var filterOfficial: TextView
    private lateinit var filterDepartment: TextView
    private lateinit var homeProfileImage: ImageView

    private val pinnedPosts = mutableListOf<Post>()
    private val latestPosts = mutableListOf<Post>()

    private var currentFilter = "official"
    private var departmentWall = ""

    private val handler = Handler(Looper.getMainLooper())
    private var progressAnimator: ValueAnimator? = null
    private var isUserInteractingWithPager = false
    private var autoScrollDelayMs = 12000L

    private val smartStackRunnable = object : Runnable {
        override fun run() {
            if (!isAdded || !::pinnedPager.isInitialized || pinnedPosts.size <= 1 || isUserInteractingWithPager) {
                return
            }

            val next = (pinnedPager.currentItem + 1) % pinnedPosts.size
            pinnedPager.setCurrentItem(next, true)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        pinnedPager = view.findViewById(R.id.pinnedPager)
        pinnedProgress = view.findViewById(R.id.pinnedProgress)
        latestRecycler = view.findViewById(R.id.latestPostsRecycler)
        messagesRecycler = view.findViewById(R.id.recentMessagesRecycler)
        filterOfficial = view.findViewById(R.id.filterOfficial)
        filterDepartment = view.findViewById(R.id.filterDepartment)
        homeProfileImage = view.findViewById(R.id.homeProfileImage)

        //Load user profile image
        auth.currentUser?.photoUrl?.let { uri ->
            Glide.with(requireContext())
                .load(uri)
                .placeholder(R.drawable.profile)
                .error(R.drawable.profile)
                .circleCrop()
                .into(homeProfileImage)
        }

        latestRecycler.layoutManager = LinearLayoutManager(requireContext())
        messagesRecycler.layoutManager = LinearLayoutManager(requireContext())

        pinnedPager.orientation = ViewPager2.ORIENTATION_VERTICAL
        pinnedPager.offscreenPageLimit = 3
        pinnedPager.setPageTransformer { page, position ->
            val absPos = kotlin.math.abs(position)

            val scale = 0.95f - (absPos * 0.07f)
            page.scaleX = scale.coerceAtLeast(0.88f)
            page.scaleY = scale.coerceAtLeast(0.88f)

            page.translationY = -position * 24f
            page.alpha = (1f - absPos * 0.18f).coerceAtLeast(0.72f)
        }

        val internalRecycler = pinnedPager.getChildAt(0)
        internalRecycler?.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    isUserInteractingWithPager = true
                    pauseSmartStack()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isUserInteractingWithPager = false
                    resumeSmartStackWithDelay()
                }
            }
            false
        }

        pinnedPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {

            override fun onPageScrollStateChanged(state: Int) {
                super.onPageScrollStateChanged(state)

                when (state) {
                    ViewPager2.SCROLL_STATE_DRAGGING -> {
                        isUserInteractingWithPager = true
                        pauseSmartStack()
                    }

                    ViewPager2.SCROLL_STATE_IDLE -> {
                        if (isUserInteractingWithPager) {
                            isUserInteractingWithPager = false
                            resumeSmartStackWithoutResetJump()
                        }
                    }
                }
            }

            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)

                if (!isUserInteractingWithPager) {
                    restartProgressAndTimer()
                }
            }
        })

        filterOfficial.setOnClickListener {
            currentFilter = "official"
            updateFilterUi()
            loadPosts()
        }

        filterDepartment.setOnClickListener {
            currentFilter = "department"
            updateFilterUi()
            loadPosts()
        }

        updateFilterUi()
        loadUserDepartment()
        loadRecentMessages()

        return view
    }

    override fun onResume() {
        super.onResume()
//        loadUserDepartment()
        if (pinnedPosts.isNotEmpty()) {
            startSmartStack()
        }
    }

    override fun onPause() {
        super.onPause()
        pauseSmartStack()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        handler.removeCallbacksAndMessages(null)
        progressAnimator?.cancel()
    }

    private fun updateFilterUi() {
        if (currentFilter == "official") {
            filterOfficial.setBackgroundResource(R.drawable.filter_chip_selected)
            filterDepartment.setBackgroundResource(R.drawable.filter_chip_unselected)
            filterOfficial.setTextColor(Color.WHITE)
            filterDepartment.setTextColor(Color.parseColor("#333333"))
        } else {
            filterOfficial.setBackgroundResource(R.drawable.filter_chip_unselected)
            filterDepartment.setBackgroundResource(R.drawable.filter_chip_selected)
            filterOfficial.setTextColor(Color.parseColor("#333333"))
            filterDepartment.setTextColor(Color.WHITE)
        }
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
    }

    private fun loadPosts() {
        val wall = if (currentFilter == "official") "official" else departmentWall

        if (wall.isBlank()) {
            pinnedPosts.clear()
            latestPosts.clear()

            pinnedPager.adapter = PinnedAdapter(
                posts = emptyList(),
                onClick = { },
                onAuthorClick = { }
            )

            latestRecycler.adapter = PostAdapter(
                posts = emptyList(),
                onClick = { },
                onAuthorClick = { }
            )

            pauseSmartStack()
            pinnedProgress.progress = 0
            return
        }

        db.collection("posts")
            .whereEqualTo("wall", wall)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(10)
            .get()
            .addOnSuccessListener { snap ->
                val allPosts = snap.documents.mapNotNull {
                    it.toObject(Post::class.java)?.copy(id = it.id)
                }

                // --- Hydrate profile photos before populating adapters ---
                attachAuthorProfilePhotos(allPosts) { hydratedPosts ->
                    pinnedPosts.clear()
                    latestPosts.clear()

                    pinnedPosts.addAll(hydratedPosts.take(2))
                    latestPosts.addAll(hydratedPosts.filter { isLatest(it) }.take(2))

                    pinnedPager.adapter = PinnedAdapter(
                        posts = pinnedPosts,
                        onClick = { post -> openFullPost(post) },
                        onAuthorClick = { post -> showPublicProfileDialog(post) }
                    )

                    latestRecycler.adapter = PostAdapter(
                        posts = latestPosts,
                        onClick = { post -> openFullPost(post) },
                        onAuthorClick = { post -> showPublicProfileDialog(post) }
                    )

                    if (pinnedPosts.isNotEmpty()) {
                        pinnedPager.post {
                            startSmartStack()
                        }
                    } else {
                        pauseSmartStack()
                        pinnedProgress.progress = 0
                    }
                }
            }
            .addOnFailureListener {
                pauseSmartStack()
                pinnedProgress.progress = 0
            }
    }

    private fun isLatest(post: Post): Boolean {
        val ts = post.createdAt ?: return false
        val diff = System.currentTimeMillis() - ts.toDate().time
        return diff <= 24 * 60 * 60 * 1000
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

    private fun loadRecentMessages() {
        val myUid = auth.currentUser?.uid ?: return

        db.collection("threads")
            .whereArrayContains("participants", myUid)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(3)
            .get()
            .addOnSuccessListener { snap ->
                val previews = mutableListOf<MessagePreview>()

                for (doc in snap.documents) {
                    val participants = (doc.get("participants") as? List<*>)?.filterIsInstance<String>().orEmpty()
                    val otherUid = participants.firstOrNull { it != myUid } ?: continue
                    val lastMessage = doc.getString("lastMessage") ?: ""

                    previews.add(
                        MessagePreview(
                            uid = otherUid,
                            lastMessage = lastMessage
                        )
                    )
                }

                loadProfilesForMessages(previews)
            }
            .addOnFailureListener {
                messagesRecycler.adapter = RecentMessagesAdapter(emptyList())
            }
    }

    private fun loadProfilesForMessages(previews: List<MessagePreview>) {
        if (previews.isEmpty()) {
            messagesRecycler.adapter = RecentMessagesAdapter(emptyList())
            return
        }

        val result = mutableListOf<MessagePreview>()
        var remaining = previews.size

        for (preview in previews) {
            db.collection("publicProfiles")
                .document(preview.uid)
                .get()
                .addOnSuccessListener { doc ->
                    val name = doc.getString("displayName") ?: "User"
                    val photo = doc.getString("photoURL") ?: ""

                    result.add(
                        MessagePreview(
                            uid = preview.uid,
                            lastMessage = preview.lastMessage,
                            name = name,
                            photoUrl = photo
                        )
                    )

                    remaining--
                    if (remaining == 0) {
                        messagesRecycler.adapter = RecentMessagesAdapter(result)
                    }
                }
                .addOnFailureListener {
                    result.add(preview)
                    remaining--
                    if (remaining == 0) {
                        messagesRecycler.adapter = RecentMessagesAdapter(result)
                    }
                }
        }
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
        profileSubtitle.text = "Faculty"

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

        openChatThread(
            threadId = threadId,
            otherUid = otherUid,
            otherName = post.authorName,
            otherPhotoUrl = post.photoUrl
        )
    }

    private fun buildThreadId(uid1: String, uid2: String): String {
        return if (uid1 < uid2) "${uid1}_${uid2}" else "${uid2}_${uid1}"
    }

    private fun openChatThread(
        threadId: String,
        otherUid: String,
        otherName: String,
        otherPhotoUrl: String?
    ) {
        val intent = Intent(requireContext(), ChatActivity::class.java).apply {
            putExtra("threadId", threadId)
            putExtra("otherUid", otherUid)
            putExtra("otherUserName", otherName)
            putExtra("otherUserPhotoUrl", otherPhotoUrl ?: "")
        }
        startActivity(intent)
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
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(timestamp.toDate())
        }
    }

    private fun getAutoScrollDelayForPost(post: Post?): Long {
        val textLength = ((post?.title ?: "").length + (post?.content ?: "").length)

        return when {
            textLength < 80 -> 12000L
            textLength < 180 -> 14000L
            else -> 17000L
        }
    }

    private fun startProgressForCurrentCard() {
        if (!::pinnedProgress.isInitialized || !::pinnedPager.isInitialized) return

        val currentPost = pinnedPosts.getOrNull(pinnedPager.currentItem)
        autoScrollDelayMs = getAutoScrollDelayForPost(currentPost)

        progressAnimator?.cancel()
        pinnedProgress.progress = 0

        progressAnimator = ValueAnimator.ofInt(0, 100).apply {
            duration = autoScrollDelayMs
            addUpdateListener { animator ->
                pinnedProgress.progress = animator.animatedValue as Int
            }
            start()
        }
    }

    private fun resumeSmartStackWithoutResetJump() {
        handler.removeCallbacks(smartStackRunnable)
        progressAnimator?.cancel()
        pinnedProgress.progress = 0

        handler.postDelayed({
            if (isAdded && !isUserInteractingWithPager) {
                restartProgressAndTimer()
            }
        }, 600)
    }

    private fun restartProgressAndTimer() {
        if (!::pinnedPager.isInitialized || pinnedPosts.isEmpty()) return

        val currentPost = pinnedPosts.getOrNull(pinnedPager.currentItem)
        autoScrollDelayMs = getAutoScrollDelayForPost(currentPost)

        progressAnimator?.cancel()
        handler.removeCallbacks(smartStackRunnable)

        pinnedProgress.progress = 0
        startProgressForCurrentCard()
        handler.postDelayed(smartStackRunnable, autoScrollDelayMs)
    }

    private fun pauseSmartStack() {
        handler.removeCallbacks(smartStackRunnable)
        progressAnimator?.cancel()
    }

    private fun resumeSmartStackWithDelay() {
        progressAnimator?.cancel()
        pinnedProgress.progress = 0
        handler.removeCallbacks(smartStackRunnable)
        handler.postDelayed({
            if (isAdded && !isUserInteractingWithPager) {
                restartProgressAndTimer()
            }
        }, 1500)
    }

    private fun startSmartStack() {
        if (!::pinnedPager.isInitialized || pinnedPosts.isEmpty()) return
        restartProgressAndTimer()
    }

    fun onHomeTabOpened() {}

    fun showBannerFromActivity(count: Int) {}
}