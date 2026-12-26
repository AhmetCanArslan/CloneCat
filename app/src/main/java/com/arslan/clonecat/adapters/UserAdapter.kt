package com.arslan.clonecat.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.arslan.clonecat.R
import com.arslan.clonecat.databinding.ItemUserBinding
import com.arslan.clonecat.device.DeviceUser
import com.arslan.clonecat.shortcut.UserColors

class UserAdapter(
    private val onClick: (DeviceUser) -> Unit,
    private val onPinScreen: (DeviceUser) -> Unit = {},
    private val onToggleRunning: (DeviceUser) -> Unit = {}
) : RecyclerView.Adapter<UserAdapter.Holder>() {

    private val users = mutableListOf<DeviceUser>()

    fun submit(items: List<DeviceUser>) {
        users.clear()
        users.addAll(items)
        notifyDataSetChanged()
    }

    class Holder(val binding: ItemUserBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(
        ItemUserBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun getItemCount() = users.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val user = users[position]
        val context = holder.itemView.context
        holder.binding.userName.text = user.label(context)
        holder.binding.userMeta.text = context.getString(
            R.string.user_meta,
            user.id,
            if (user.running) context.getString(R.string.state_running)
            else context.getString(R.string.state_stopped)
        )
        holder.binding.typeChip.text = context.getString(user.type.labelRes)
        holder.binding.typeChip.chipBackgroundColor =
            android.content.res.ColorStateList.valueOf(UserColors.of(context, user.id, user.type))
        holder.binding.pinScreenButton.setOnClickListener { onPinScreen(user) }
        holder.binding.toggleButton.visibility = if (user.id == 0) View.GONE else View.VISIBLE
        holder.binding.toggleButton.setImageResource(
            if (user.running) R.drawable.ic_picon_stop else R.drawable.ic_picon_play_arrow
        )
        holder.binding.toggleButton.contentDescription =
            context.getString(if (user.running) R.string.action_stop_user else R.string.action_start_user)
        holder.binding.toggleButton.setOnClickListener { onToggleRunning(user) }
        holder.itemView.setOnClickListener { onClick(user) }
        holder.binding.userMeta.setOnClickListener { if (user.id != 0) onToggleRunning(user) }
    }
}
