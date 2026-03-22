package com.phinmaed.uplug

import com.google.firebase.Timestamp

data class Message(
    val fromUid: String = "",
    val toUid: String = "",
    val text: String = "",
    val createdAt: Timestamp? = null
)