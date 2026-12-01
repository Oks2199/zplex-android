package zechs.zplex.ui.episodes.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import zechs.zplex.R
import zechs.zplex.data.model.tmdb.entities.Episode
import zechs.zplex.databinding.ItemEpisodeBinding

class EpisodesAdapter(
    private val seasonHeader: View?,
    val episodeOnClick: (Episode) -> Unit,
    val episodeOnCast: (Episode) -> Unit,
    val episodeOnLongPress: (Episode) -> Unit
) : ListAdapter<EpisodeRow, RecyclerView.ViewHolder>(EpisodeDiffCallback()) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): RecyclerView.ViewHolder = if (viewType == R.layout.item_episode_header) {
        object : RecyclerView.ViewHolder(checkNotNull(seasonHeader)) {}
    } else {
        EpisodeViewHolder(
            itemBinding = ItemEpisodeBinding.inflate(LayoutInflater.from(parent.context), parent, false),
            episodesAdapter = this
        )
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int
    ) {
        if (holder is EpisodeViewHolder) holder.bind((getItem(position) as EpisodeRow.Item).episode)
    }

    override fun getItemViewType(position: Int) = when (getItem(position)) {
        EpisodeRow.Header -> R.layout.item_episode_header
        is EpisodeRow.Item -> R.layout.item_episode
    }

    fun submitEpisodes(episodes: List<Episode>, onCommitted: Runnable? = null) {
        val rows = buildList {
            if (seasonHeader != null) add(EpisodeRow.Header)
            episodes.forEach { add(EpisodeRow.Item(it)) }
        }
        submitList(rows, onCommitted)
    }
}

sealed interface EpisodeRow {
    data object Header : EpisodeRow
    data class Item(val episode: Episode) : EpisodeRow
}
