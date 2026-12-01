package zechs.zplex.ui.episodes.adapter

import androidx.recyclerview.widget.DiffUtil

class EpisodeDiffCallback : DiffUtil.ItemCallback<EpisodeRow>() {

    override fun areItemsTheSame(
        oldItem: EpisodeRow,
        newItem: EpisodeRow
    ): Boolean = if (oldItem is EpisodeRow.Item && newItem is EpisodeRow.Item) {
        oldItem.episode.id == newItem.episode.id
    } else oldItem === newItem

    override fun areContentsTheSame(
        oldItem: EpisodeRow, newItem: EpisodeRow
    ) = oldItem == newItem

}
