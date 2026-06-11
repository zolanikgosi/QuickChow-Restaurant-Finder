package com.example.foodletest.ui

import android.app.Dialog
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import com.example.foodletest.R
import com.example.foodletest.model.Post
import com.example.foodletest.model.Restaurant
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageReference
import java.util.*

class AddPostFragment : DialogFragment() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private lateinit var storage: FirebaseStorage
    private lateinit var storageRef: StorageReference
    private var selectedImageUri: Uri? = null
    private lateinit var restaurant: Restaurant
    private var currentUsername: String = ""

    // Image picker
    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            selectedImageUri = it
            val imagePreview: ImageView? = dialog?.findViewById(R.id.image_preview)
            imagePreview?.setImageURI(it)
            imagePreview?.visibility = ImageView.VISIBLE
        }
    }

    companion object {
        fun newInstance(restaurant: Restaurant): AddPostFragment {
            val fragment = AddPostFragment()
            val args = Bundle()
            args.putParcelable("restaurant", restaurant)
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Get restaurant from arguments safely
        arguments?.getParcelable<Restaurant>("restaurant")?.let {
            restaurant = it
        } ?: run {
            // Handle case where restaurant is null
            dismiss()
            return
        }

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance()
        storage = FirebaseStorage.getInstance()

        // Initialize storage reference - use the default bucket
        storageRef = storage.reference

        // Load current user's username
        loadCurrentUsername()
    }

    private fun loadCurrentUsername() {
        val currentUser = auth.currentUser
        currentUser?.let { user ->
            database.reference.child("users").child(user.uid).child("username").get()
                .addOnSuccessListener { snapshot ->
                    currentUsername = snapshot.getValue(String::class.java) ?:
                            user.displayName ?: user.email?.split('@')?.first() ?: "Foodie User"
                }
                .addOnFailureListener {
                    currentUsername = currentUser.displayName ?:
                            currentUser.email?.split('@')?.first() ?: "Foodie User"
                }
        } ?: run {
            currentUsername = "Anonymous User"
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = Dialog(requireContext())
        dialog.setContentView(R.layout.fragment_add_post)

        val uploadImageButton: Button = dialog.findViewById(R.id.upload_image_button)
        val commentEditText: EditText = dialog.findViewById(R.id.comment_edit_text)
        val submitButton: Button = dialog.findViewById(R.id.submit_button)
        val cancelButton: Button = dialog.findViewById(R.id.cancel_button)
        val progressBar: ProgressBar = dialog.findViewById(R.id.progress_bar)
        val restaurantName: TextView = dialog.findViewById(R.id.restaurant_name)

        // Set the restaurant name in the dialog
        restaurantName.text = "Posting about: ${restaurant.name}"

        // Initially hide progress bar
        progressBar.visibility = ProgressBar.GONE

        uploadImageButton.setOnClickListener {
            imagePicker.launch("image/*")
        }

        submitButton.setOnClickListener {
            val comment = commentEditText.text.toString().trim()
            if (comment.isEmpty()) {
                Toast.makeText(requireContext(), "Please enter a comment", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val currentUser = auth.currentUser
            if (currentUser == null) {
                Toast.makeText(requireContext(), "Please log in to post", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Show progress and disable buttons
            progressBar.visibility = ProgressBar.VISIBLE
            submitButton.isEnabled = false
            uploadImageButton.isEnabled = false
            cancelButton.isEnabled = false

            uploadPost(comment, currentUser.uid, currentUser.email ?: "Anonymous")
        }

        cancelButton.setOnClickListener {
            dismiss()
        }

        return dialog
    }

    private fun uploadPost(comment: String, userId: String, userEmail: String) {
        val postId = UUID.randomUUID().toString()

        if (selectedImageUri != null) {
            // Create a simpler storage path to avoid issues
            val imageRef = storageRef.child("post_images/$postId.jpg")

            // Upload the file with proper error handling
            val uploadTask = imageRef.putFile(selectedImageUri!!)

            uploadTask.addOnProgressListener { taskSnapshot ->
                val progress = (100.0 * taskSnapshot.bytesTransferred / taskSnapshot.totalByteCount)
                // You can update a progress bar here if needed
            }

            uploadTask.addOnSuccessListener { taskSnapshot ->
                // Get the download URL
                imageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                    savePostToDatabase(postId, comment, userId, userEmail, downloadUri.toString())
                }.addOnFailureListener { exception ->
                    // Re-enable buttons on failure
                    resetUIState()
                    Toast.makeText(requireContext(), "Failed to get image URL: ${exception.message}", Toast.LENGTH_LONG).show()
                }
            }.addOnFailureListener { exception ->
                // Re-enable buttons on failure
                resetUIState()

                // More detailed error handling
                when {
                    exception.message?.contains("canceled", ignoreCase = true) == true -> {
                        Toast.makeText(requireContext(), "Upload canceled", Toast.LENGTH_SHORT).show()
                    }
                    exception.message?.contains("network", ignoreCase = true) == true -> {
                        Toast.makeText(requireContext(), "Network error. Please check your connection.", Toast.LENGTH_LONG).show()
                    }
                    exception.message?.contains("permission", ignoreCase = true) == true -> {
                        Toast.makeText(requireContext(), "Storage permission denied", Toast.LENGTH_LONG).show()
                    }
                    else -> {
                        Toast.makeText(requireContext(), "Image upload failed: ${exception.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        } else {
            // No image, just save the post
            savePostToDatabase(postId, comment, userId, userEmail, "")
        }
    }

    private fun savePostToDatabase(postId: String, comment: String, userId: String, userEmail: String, imageUrl: String) {
        val post = Post(
            id = postId,
            restaurantId = restaurant.id,
            restaurantName = restaurant.name,
            userId = userId,
            userEmail = userEmail,
            username = currentUsername,
            imageUrl = imageUrl,
            comment = comment,
            timestamp = System.currentTimeMillis()
        )

        database.reference.child("posts").child(postId).setValue(post)
            .addOnSuccessListener {
                Toast.makeText(requireContext(), "Post added successfully!", Toast.LENGTH_SHORT).show()
                dismiss()
            }
            .addOnFailureListener { exception ->
                resetUIState()
                Toast.makeText(requireContext(), "Failed to add post: ${exception.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun resetUIState() {
        val progressBar: ProgressBar? = dialog?.findViewById(R.id.progress_bar)
        val submitButton: Button? = dialog?.findViewById(R.id.submit_button)
        val uploadImageButton: Button? = dialog?.findViewById(R.id.upload_image_button)
        val cancelButton: Button? = dialog?.findViewById(R.id.cancel_button)

        progressBar?.visibility = ProgressBar.GONE
        submitButton?.isEnabled = true
        uploadImageButton?.isEnabled = true
        cancelButton?.isEnabled = true
    }
}