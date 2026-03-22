package com.phinmaed.uplug

data class Post(
    val id: String = "",
    val title: String = "",
    val content: String = "",
    val authorName: String = "",
    val authorEmail: String = "",
    val authorUid: String = "",
    val wall: String = "",
    val align: String = "left",
    val createdAt: com.google.firebase.Timestamp? = null,
    var photoUrl: String = ""
)