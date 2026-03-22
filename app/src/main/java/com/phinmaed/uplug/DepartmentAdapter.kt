package com.phinmaed.uplug

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView

class DepartmentAdapter(
    private val items: List<departmentData>,
    private val onClick: (departmentData) -> Unit
) : RecyclerView.Adapter<DepartmentAdapter.DepartmentViewHolder>() {

    private var selectedPosition = -1

    inner class DepartmentViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val card: CardView = view.findViewById(R.id.departmentCard)
        val icon: ImageView = view.findViewById(R.id.departmentIcon)
        val name: TextView = view.findViewById(R.id.tv_departmentName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DepartmentViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_departments, parent, false)
        return DepartmentViewHolder(view)
    }

    override fun onBindViewHolder(holder: DepartmentViewHolder, position: Int) {
        val item = items[position]

        holder.icon.setImageResource(item.icon)
        holder.name.text = item.departmentName

        val selected = position == selectedPosition
        holder.card.alpha = if (selected) 1f else 0.7f
        holder.card.scaleX = if (selected) 1.05f else 1f
        holder.card.scaleY = if (selected) 1.05f else 1f

        holder.card.setOnClickListener {
            val previous = selectedPosition
            selectedPosition = position
            if (previous != -1) notifyItemChanged(previous)
            notifyItemChanged(selectedPosition)
            onClick(item)
        }
    }

    override fun getItemCount(): Int = items.size
}