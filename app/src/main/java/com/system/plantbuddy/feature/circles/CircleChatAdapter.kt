package com.system.plantbuddy.feature.circles

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.system.plantbuddy.R
import com.system.plantbuddy.data.model.CircleMessage
import com.system.plantbuddy.data.model.SharedCirclePlant
import com.system.plantbuddy.domain.validator.CircleChatValidator
import com.system.plantbuddy.ui.PlantImageLoader

class CircleChatAdapter(
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val onTaggedPlantClick: (CircleMessage, SharedCirclePlant?) -> Unit,
    private val onDeleteMessageClick: (CircleMessage) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var messages: List<CircleMessage> = emptyList()
    private var sharedPlantsById: Map<String, SharedCirclePlant> = emptyMap()

    class MineViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val llBubble: View = view.findViewById(R.id.llChatBubbleMine)
        val tvBody: TextView = view.findViewById(R.id.tvChatBodyMine)
        val llPlantTag: View = view.findViewById(R.id.llChatPlantTagMine)
        val ivPlantThumb: ImageView = view.findViewById(R.id.ivChatPlantThumbMine)
        val tvPlantName: TextView = view.findViewById(R.id.tvChatPlantNameMine)
        val tvPlantMeta: TextView = view.findViewById(R.id.tvChatPlantMetaMine)
        val tvPlantAction: TextView = view.findViewById(R.id.tvChatPlantActionMine)
        val tvTime: TextView = view.findViewById(R.id.tvChatTimeMine)
        val tvDelete: TextView = view.findViewById(R.id.tvChatDeleteMine)
    }

    class OtherViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvSenderInitial: TextView = view.findViewById(R.id.tvChatSenderInitial)
        val tvSenderName: TextView = view.findViewById(R.id.tvChatSenderName)
        val tvBody: TextView = view.findViewById(R.id.tvChatBodyOther)
        val llPlantTag: View = view.findViewById(R.id.llChatPlantTagOther)
        val ivPlantThumb: ImageView = view.findViewById(R.id.ivChatPlantThumbOther)
        val tvPlantName: TextView = view.findViewById(R.id.tvChatPlantNameOther)
        val tvPlantMeta: TextView = view.findViewById(R.id.tvChatPlantMetaOther)
        val tvPlantAction: TextView = view.findViewById(R.id.tvChatPlantActionOther)
        val tvTime: TextView = view.findViewById(R.id.tvChatTimeOther)
    }

    override fun getItemViewType(position: Int): Int =
        if (messages[position].isMine) VIEW_TYPE_MINE else VIEW_TYPE_OTHER

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_MINE) {
            MineViewHolder(inflater.inflate(R.layout.item_circle_chat_message_mine, parent, false))
        } else {
            OtherViewHolder(inflater.inflate(R.layout.item_circle_chat_message_other, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = messages[position]
        val now = clock()
        val formattedTime = CircleChatValidator.formatTimestamp(message.createdAtMillis, now)
        val linkedPlant = message.plantId?.let { sharedPlantsById[it] }
        val thumbPx = (PLANT_TAG_THUMB_DP * holder.itemView.resources.displayMetrics.density).toInt()

        when (holder) {
            is MineViewHolder -> {
                holder.tvBody.text = message.body
                holder.tvTime.text = formattedTime
                bindPlantTag(
                    contextView = holder.itemView,
                    container = holder.llPlantTag,
                    ivThumb = holder.ivPlantThumb,
                    tvName = holder.tvPlantName,
                    tvMeta = holder.tvPlantMeta,
                    tvAction = holder.tvPlantAction,
                    message = message,
                    linkedPlant = linkedPlant,
                    thumbPx = thumbPx,
                )
                holder.tvDelete.setOnClickListener {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        onDeleteMessageClick(messages[pos])
                    }
                }
                holder.llBubble.setOnLongClickListener {
                    val pos = holder.bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        onDeleteMessageClick(messages[pos])
                        true
                    } else {
                        false
                    }
                }
            }
            is OtherViewHolder -> {
                holder.tvSenderInitial.text = CircleChatValidator.extractSenderInitial(message.senderDisplayName)
                holder.tvSenderName.text = message.senderDisplayName
                holder.tvBody.text = message.body
                holder.tvTime.text = formattedTime
                bindPlantTag(
                    contextView = holder.itemView,
                    container = holder.llPlantTag,
                    ivThumb = holder.ivPlantThumb,
                    tvName = holder.tvPlantName,
                    tvMeta = holder.tvPlantMeta,
                    tvAction = holder.tvPlantAction,
                    message = message,
                    linkedPlant = linkedPlant,
                    thumbPx = thumbPx,
                )
            }
        }
    }

    private fun bindPlantTag(
        contextView: View,
        container: View,
        ivThumb: ImageView,
        tvName: TextView,
        tvMeta: TextView,
        tvAction: TextView,
        message: CircleMessage,
        linkedPlant: SharedCirclePlant?,
        thumbPx: Int,
    ) {
        if (!message.hasTaggedPlant && linkedPlant == null) {
            container.visibility = View.GONE
            container.setOnClickListener(null)
            return
        }

        val context = contextView.context
        container.visibility = View.VISIBLE
        val displayName = linkedPlant?.plant?.name
            ?: message.plantName.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.circle_chat_plant_card_shared)
        tvName.text = displayName

        if (linkedPlant != null) {
            val photoCount = linkedPlant.timelineSummary.totalSnapshots
            tvMeta.text = if (linkedPlant.isOwnedByCurrentUser) {
                if (photoCount > 0) {
                    context.getString(R.string.circle_chat_plant_card_yours_photos, photoCount)
                } else {
                    context.getString(R.string.circle_chat_plant_card_yours)
                }
            } else {
                if (photoCount > 0) {
                    context.getString(
                        R.string.circle_chat_plant_card_member_photos,
                        linkedPlant.ownerDisplayName,
                        photoCount,
                    )
                } else {
                    context.getString(R.string.circle_chat_plant_card_member, linkedPlant.ownerDisplayName)
                }
            }
            tvAction.visibility = View.VISIBLE
            val bestPhotoUri = linkedPlant.timelineSummary.latestPhoto?.photo?.imageUri
                ?.takeIf { it.isNotBlank() }
                ?: linkedPlant.plant.imageUri
            PlantImageLoader.loadThumbnail(ivThumb, bestPhotoUri, thumbPx)
        } else {
            tvMeta.text = context.getString(R.string.circle_chat_plant_card_shared)
            tvAction.visibility = View.GONE
            PlantImageLoader.loadThumbnail(ivThumb, "", thumbPx)
        }

        container.setOnClickListener {
            onTaggedPlantClick(message, linkedPlant)
        }
    }

    override fun getItemCount(): Int = messages.size

    fun updateData(
        newMessages: List<CircleMessage>,
        sharedPlants: List<SharedCirclePlant>,
    ) {
        val oldMessages = messages
        val oldPlantsById = sharedPlantsById
        val updatedMessages = newMessages.toList()
        val updatedPlantsById = sharedPlants.associateBy { it.plant.id }

        val diff = DiffUtil.calculateDiff(
            object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = oldMessages.size
                override fun getNewListSize(): Int = updatedMessages.size

                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    oldMessages[oldItemPosition].id == updatedMessages[newItemPosition].id

                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    val oldMsg = oldMessages[oldItemPosition]
                    val newMsg = updatedMessages[newItemPosition]
                    if (oldMsg != newMsg) return false
                    val oldPlant = oldMsg.plantId?.let { oldPlantsById[it] }
                    val newPlant = newMsg.plantId?.let { updatedPlantsById[it] }
                    return oldPlant == newPlant
                }
            },
        )
        messages = updatedMessages
        sharedPlantsById = updatedPlantsById
        diff.dispatchUpdatesTo(this)
    }

    companion object {
        private const val VIEW_TYPE_MINE = 1
        private const val VIEW_TYPE_OTHER = 2
        private const val PLANT_TAG_THUMB_DP = 44
    }
}
