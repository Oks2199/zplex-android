package zechs.zplex.ui.shared_adapters.media

import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import zechs.zplex.R
import zechs.zplex.data.model.PosterSize
import zechs.zplex.data.model.tmdb.entities.Media
import zechs.zplex.databinding.ItemMediaBinding
import zechs.zplex.ui.shared_adapters.showWatchedBadge
import zechs.zplex.utils.Constants.TMDB_IMAGE_PREFIX
import zechs.zplex.utils.glide.GlideApp
import zechs.zplex.utils.util.Converter
import java.time.format.DateTimeFormatter
import java.util.Locale

class MediaViewHolder(
    private val itemBinding: ItemMediaBinding,
    val mediaAdapter: MediaAdapter
) : RecyclerView.ViewHolder(itemBinding.root) {

    fun bind(media: Media, watched: Boolean, position: Int) {

        val mediaPosterUrl = if (media.poster_path == null) {
            R.drawable.no_poster
        } else {
            "${TMDB_IMAGE_PREFIX}/${PosterSize.w342}${media.poster_path}"
        }

        val rating = "${media.vote_average?.div(2) ?: 0.0}"

        itemBinding.apply {
            seasonNumber.text = media.name ?: media.title
            val rank = (position + 1).takeIf { mediaAdapter.posterStyle == MediaAdapter.PosterStyle.RANKED }
            val date = if (mediaAdapter.posterStyle == MediaAdapter.PosterStyle.CINEMA) {
                Converter.parseIsoDateOrNull(media.release_date)?.format(cinemaDateFormat)
            } else null
            posterRank.isVisible = rank != null
            posterRank.text = rank?.toString()
            posterDate.isVisible = date != null
            posterDate.text = date
            root.contentDescription = when {
                rank != null -> root.context.getString(R.string.discovery_rank_description, rank, seasonNumber.text)
                date != null -> root.context.getString(R.string.discovery_release_description, seasonNumber.text, date)
                mediaAdapter.rating -> null
                else -> seasonNumber.text
            }
            episodeCount.text = rating.take(3)
            if (mediaAdapter.rating) {
                ratingView.isVisible = true
            }
            GlideApp.with(itemPoster.context)
                .load(mediaPosterUrl)
                .placeholder(R.drawable.no_poster)
                .into(itemPoster)
            root.setOnClickListener {
                mediaAdapter.mediaOnClick.invoke(media)
            }
            mediaAdapter.mediaOnLongClick?.let { onLongClick ->
                root.setOnLongClickListener {
                    onLongClick(media)
                    true
                }
            }
        }
        bindWatched(watched)

    }

    fun bindWatched(watched: Boolean) = itemBinding.run {
        root.showWatchedBadge(itemPoster, watchedBadge, watched)
    }

    companion object {
        private val cinemaDateFormat = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)
    }
}
