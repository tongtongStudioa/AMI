package com.tongtongstudio.ami.adapter

import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

abstract class BaseAdapter<T>() :
    RecyclerView.Adapter<ViewHolder<T>>() {

    open val elementsList = mutableListOf<T>()

    override fun onBindViewHolder(holder: ViewHolder<T>, position: Int) {
        val element = elementsList[position]
        holder.bind(element)
    }

    override fun getItemCount(): Int {
        return elementsList.size
    }

    fun getElements(): List<T> {
        return elementsList.toList()
    }

    fun submitList(newList: List<T>) {
        val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = elementsList.size
            override fun getNewListSize(): Int = newList.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return areItemsTheSame(elementsList[oldItemPosition], newList[newItemPosition])
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return areContentsTheSame(elementsList[oldItemPosition], newList[newItemPosition])
            }
        })
        elementsList.clear()
        elementsList.addAll(newList)
        diffResult.dispatchUpdatesTo(this)
    }

    open fun areItemsTheSame(oldItem: T, newItem: T): Boolean {
        return oldItem == newItem
    }

    open fun areContentsTheSame(oldItem: T, newItem: T): Boolean {
        return oldItem == newItem
    }
}