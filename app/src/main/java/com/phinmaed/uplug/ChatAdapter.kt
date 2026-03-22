package com.phinmaed.uplug

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatAdapter(
    private val messages: List<Message>,
    private val myId: String
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_SENT = 1
        private const val TYPE_RECEIVED = 2
    }

    private val db = FirebaseFirestore.getInstance()

    private var otherUserPhotoUrl: String = ""

    fun setOtherUserPhoto(url: String) {
        otherUserPhotoUrl = url
    }

    override fun getItemViewType(position: Int): Int {
        return if (messages[position].fromUid == myId) TYPE_SENT else TYPE_RECEIVED
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_SENT) {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.message_item_sent, parent, false)
            SentViewHolder(view)
        } else {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.message_item_received, parent, false)
            ReceivedViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {

        val message = messages[position]

        when (holder) {
            is SentViewHolder -> holder.bind(message)
            is ReceivedViewHolder -> holder.bind(message)
        }
    }

    override fun getItemCount() = messages.size

    private fun formatTime(message: Message): String {
        val ts = message.createdAt?.toDate() ?: Date()
        return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(ts)
    }

    inner class SentViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val text: TextView = itemView.findViewById(R.id.sentMessageText)
        private val time: TextView = itemView.findViewById(R.id.sentMessageTime)

        fun bind(message: Message) {
            text.text = message.text
            time.text = formatTime(message)
        }
    }

    inner class ReceivedViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {

        private val text: TextView = itemView.findViewById(R.id.receivedMessageText)
        private val time: TextView = itemView.findViewById(R.id.receivedMessageTime)
        private val profilePic: ImageView =
            itemView.findViewById(R.id.receivedMessageProfilePic)

        fun bind(message: Message) {

            text.text = message.text
            time.text = formatTime(message)

            Glide.with(profilePic.context)
                .load(otherUserPhotoUrl)
                .placeholder(R.drawable.profile)
                .error(R.drawable.profile)
                .circleCrop()
                .into(profilePic)
        }
    }
}