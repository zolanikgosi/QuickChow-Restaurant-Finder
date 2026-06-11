package com.example.foodletest.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.foodletest.R
import com.example.foodletest.model.Post

class PostsAdapter(private val posts: List<Post>) :
    RecyclerView.Adapter<PostsAdapter.PostViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PostViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_post, parent, false)
        return PostViewHolder(view)
    }

    override fun onBindViewHolder(holder: PostViewHolder, position: Int) {
        holder.bind(posts[position])
    }

    override fun getItemCount() = posts.size

    class PostViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val userName: TextView = itemView.findViewById(R.id.user_name)
        private val postImage: ImageView = itemView.findViewById(R.id.post_image)
        private val postComment: TextView = itemView.findViewById(R.id.post_comment)
        private val postDate: TextView = itemView.findViewById(R.id.post_date)
        private val restaurantName: TextView = itemView.findViewById(R.id.restaurant_name)

        fun bind(post: Post) {
            // Use username if available, otherwise fall back to email
            val displayName = if (post.username.isNotEmpty()) {
                post.username
            } else {
                post.userEmail.split('@').first() // Use part before @ in email
            }
            userName.text = displayName
            postComment.text = post.comment
            restaurantName.text = "at ${post.restaurantName}"

            // Format timestamp to readable date
            val date = java.text.SimpleDateFormat("MMM dd, yyyy 'at' hh:mm a")
                .format(java.util.Date(post.timestamp))
            postDate.text = date

            // Load image with Glide
            if (post.imageUrl.isNotEmpty()) {
                postImage.visibility = View.VISIBLE
                Glide.with(itemView)
                    .load(post.imageUrl)
                    .centerCrop()
                    .placeholder(R.drawable.image_background)
                    .error(R.drawable.image_background)
                    .into(postImage)
            } else {
                postImage.visibility = View.GONE
            }
        }
    }
}