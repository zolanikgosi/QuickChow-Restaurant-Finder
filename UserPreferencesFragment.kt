package com.example.foodletest.ui

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.foodletest.databinding.FragmentUserPreferencesBinding
import com.example.foodletest.model.Restaurant
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.launch

class UserPreferencesFragment : Fragment() {

    private var _binding: FragmentUserPreferencesBinding? = null
    private val binding get() = _binding!!

    private lateinit var auth: FirebaseAuth
    private lateinit var adapter: FavouriteAdapter

    private lateinit var database: DatabaseReference

    private val userId: String?
        get() = auth.currentUser?.uid

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentUserPreferencesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance().reference.child("favourites")

        adapter = FavouriteAdapter { restaurant ->
            Log.d("UserPrefsFragment", "Clicked: ${restaurant.name}")
        }

        binding.favoritesRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.favoritesRecycler.adapter = adapter

        observeFavorites()
    }

    private fun observeFavorites() {
        lifecycleScope.launch {
            getFavoritesFlow().collectLatest { favs ->
                adapter.submitList(favs)
                Log.d("UserPrefsFragment", "Loaded ${favs.size} favourites")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun getFavoritesFlow() = callbackFlow<List<Restaurant>> {
        val uid = userId ?: run {
            close()
            return@callbackFlow
        }

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val favs = mutableListOf<Restaurant>()
                for (child in snapshot.children) {
                    val restaurant = child.getValue(Restaurant::class.java)
                    if (restaurant != null) favs.add(restaurant)
                }
                trySend(favs).isSuccess
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        database.child(uid).addValueEventListener(listener)
        awaitClose { database.child(uid).removeEventListener(listener) }
    }
}
