package com.example.foodletest.model

import android.os.Parcel
import android.os.Parcelable

data class Post(
    val id: String = "",
    val restaurantId: String = "",
    val restaurantName: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val username: String = "", // New field for display name
    val imageUrl: String = "",
    val comment: String = "",
    val timestamp: Long = System.currentTimeMillis()
) : Parcelable {
    constructor(parcel: Parcel) : this(
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readString() ?: "", // Read username
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readLong()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(id)
        parcel.writeString(restaurantId)
        parcel.writeString(restaurantName)
        parcel.writeString(userId)
        parcel.writeString(userEmail)
        parcel.writeString(username) // Write username
        parcel.writeString(imageUrl)
        parcel.writeString(comment)
        parcel.writeLong(timestamp)
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object CREATOR : Parcelable.Creator<Post> {
        override fun createFromParcel(parcel: Parcel): Post {
            return Post(parcel)
        }

        override fun newArray(size: Int): Array<Post?> {
            return arrayOfNulls(size)
        }
    }
}