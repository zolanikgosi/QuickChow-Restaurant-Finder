package com.example.foodletest.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.foodletest.R

import com.example.foodletest.model.Restaurant

class FavouriteAdapter(
    private val onItemClick: (Restaurant) -> Unit
) : ListAdapter<Restaurant, FavouriteAdapter.FavouriteViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FavouriteViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_favourite_restaurant, parent, false)
        return FavouriteViewHolder(view)
    }

    override fun onBindViewHolder(holder: FavouriteViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class FavouriteViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val name: TextView = itemView.findViewById(R.id.restaurant_name)
        private val category: TextView = itemView.findViewById(R.id.restaurant_category)

        fun bind(restaurant: Restaurant) {
            name.text = restaurant.name
            category.text = restaurant.category ?: "N/A"
            itemView.setOnClickListener { onItemClick(restaurant) }
        }
    }
    class DiffCallback : DiffUtil.ItemCallback<Restaurant>() {
        override fun areItemsTheSame(oldItem: Restaurant, newItem: Restaurant) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Restaurant, newItem: Restaurant) = oldItem == newItem
    }
}