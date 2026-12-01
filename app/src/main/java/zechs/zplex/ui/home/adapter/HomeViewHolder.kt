package zechs.zplex.ui.home.adapter

import android.view.LayoutInflater
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import zechs.zplex.R
import zechs.zplex.databinding.ItemHeadingBinding
import zechs.zplex.databinding.ItemHomeActionButtonBinding
import zechs.zplex.databinding.ItemHomeActionsBinding
import zechs.zplex.databinding.ItemHomeHeadingBinding
import zechs.zplex.databinding.ItemAttributionBinding
import zechs.zplex.databinding.ItemDiscoveryHeadingBinding
import zechs.zplex.databinding.ItemListBinding
import zechs.zplex.ui.home.adapter.watched.WatchedDataAdapter
import zechs.zplex.ui.shared_adapters.banner.BannerAdapter
import zechs.zplex.ui.shared_adapters.media.MediaAdapter
import zechs.zplex.ui.shared_adapters.media.MediaAdapter.PosterStyle
import zechs.zplex.utils.ext.isTelevision

sealed class HomeViewHolder(
    binding: ViewBinding
) : RecyclerView.ViewHolder(binding.root) {

    class PlainHeadingViewHolder(
        private val itemBinding: ItemHeadingBinding
    ) : HomeViewHolder(itemBinding) {
        fun bind(item: HomeDataModel.Header) {
            itemBinding.tvText.text = item.heading
        }
    }

    class HeadingViewHolder(
        private val itemBinding: ItemHomeHeadingBinding,
        private val listener: HomeClickListener
    ) : HomeViewHolder(itemBinding) {
        fun bind(item: HomeDataModel.Header) {
            itemBinding.tvText.text = item.heading
            itemBinding.subtitle.isVisible = !item.subtitle.isNullOrBlank()
            itemBinding.subtitle.text = item.subtitle
            val genre = item.section.genre
            val platforms = item.section == HomeDataModel.Section.MY_PLATFORMS
            itemBinding.headingAction.apply {
                isVisible = genre != null || platforms
                setText(if (platforms) R.string.modify_platforms else R.string.discovery_view_all)
                contentDescription = genre?.let {
                    context.getString(R.string.discovery_view_all_genre, item.heading)
                } ?: context.getString(R.string.choose_my_platforms)
                setOnClickListener {
                    if (genre != null) listener.onOpenGenre(genre)
                    else if (platforms) listener.onChoosePlatforms()
                }
            }
        }
    }

    class ActionsViewHolder(
        private val itemBinding: ItemHomeActionsBinding,
        private val listener: HomeClickListener
    ) : HomeViewHolder(itemBinding) {
        fun bind(item: HomeDataModel.Actions) {
            itemBinding.actions.removeAllViews()
            when (item.kind) {
                HomeDataModel.ActionKind.GENRE_SHORTCUTS -> {
                    item.genres.forEach { genre ->
                        addButton(genre.label) { listener.onJumpToGenre(genre) }
                    }
                    addButton(R.string.discovery_all_genres, listener::onOpenAllGenres)
                }
                HomeDataModel.ActionKind.ALL_GENRES ->
                    addButton(R.string.discovery_all_genres, listener::onOpenAllGenres)
                HomeDataModel.ActionKind.PLATFORMS ->
                    addButton(R.string.choose_my_platforms, listener::onChoosePlatforms)
            }
        }

        private fun addButton(label: Int, action: () -> Unit) {
            val parent = itemBinding.actions
            val button = ItemHomeActionButtonBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            ).root
            button.setText(label)
            button.setOnClickListener { action() }
            parent.addView(button)
        }
    }

    class AttributionViewHolder(
        private val itemBinding: ItemAttributionBinding
    ) : HomeViewHolder(itemBinding) {
        fun bind(item: HomeDataModel.Attribution) {
            itemBinding.tvText.text = item.text
        }
    }

    class DiscoveryTitleViewHolder(
        private val itemBinding: ItemDiscoveryHeadingBinding
    ) : HomeViewHolder(itemBinding) {
        fun bind(item: HomeDataModel.DiscoveryTitle) {
            itemBinding.tvText.text = item.text
        }
    }

    class ListViewHolder(
        private val itemBinding: ItemListBinding,
        private val homeDataAdapter: HomeDataAdapter
    ) : HomeViewHolder(itemBinding) {

        private var mediaSection: HomeDataModel.Section? = null

        private val mediaAdapters = mutableMapOf<PosterStyle, MediaAdapter>()

        private fun mediaAdapter(style: PosterStyle) = mediaAdapters.getOrPut(style) {
            MediaAdapter(posterStyle = style) {
                homeDataAdapter.homeClickListener.onClickMedia(it)
            }
        }

        private val bannerAdapter by lazy {
            BannerAdapter {
                homeDataAdapter.homeClickListener.onClickMedia(it.media)
            }
        }

        private val watchedAdapter by lazy {
            WatchedDataAdapter(
                watchedOnClick = {
                    homeDataAdapter.homeClickListener.onClickWatched(it)
                },
                watchedOnLongClick = {
                    homeDataAdapter.homeClickListener.onLongClickWatched(it)
                }
            )
        }

        fun bindMedia(item: HomeDataModel.Media) {
            val style = when (item.section) {
                HomeDataModel.Section.TRENDING -> PosterStyle.RANKED
                HomeDataModel.Section.THEATRES -> PosterStyle.CINEMA
                else -> PosterStyle.DEFAULT
            }
            val mediaAdapter = mediaAdapter(style)
            itemBinding.rvList.apply {
                if (adapter !== mediaAdapter || mediaSection != item.section) {
                    mediaSection = item.section
                    adapter = mediaAdapter
                    layoutManager = object : LinearLayoutManager(
                        context, HORIZONTAL, false
                    ) {
                        override fun checkLayoutParams(lp: RecyclerView.LayoutParams?): Boolean {
                            return lp?.let {
                                it.width = if (context.isTelevision) {
                                    resources.getDimensionPixelSize(R.dimen.tv_home_poster_width)
                                } else {
                                    (0.28 * width).toInt()
                                }
                                true
                            } ?: super.checkLayoutParams(lp)
                        }
                    }
                    scrollToPosition(0)
                }
            }

            mediaAdapter.setWatchedMovies(item.watchedMovieIds)
            mediaAdapter.submitList(item.media)
        }

        fun bindWatched(item: HomeDataModel.Watched) {
            itemBinding.rvList.apply {
                adapter = watchedAdapter
                layoutManager = object : LinearLayoutManager(
                    context, HORIZONTAL, false
                ) {
                    override fun checkLayoutParams(lp: RecyclerView.LayoutParams?): Boolean {
                        return lp?.let {
                            it.width = if (context.isTelevision) {
                                resources.getDimensionPixelSize(R.dimen.tv_home_watched_width)
                            } else {
                                (0.40 * width).toInt()
                            }
                            true
                        } ?: super.checkLayoutParams(lp)
                    }
                }
            }

            watchedAdapter.differ.submitList(item.watched)
        }

        fun bindBanner(item: HomeDataModel.Banner) {

            itemBinding.rvList.apply {
                adapter = bannerAdapter
                layoutManager = LinearLayoutManager(
                    context, LinearLayoutManager.HORIZONTAL, false
                )
            }
            bannerAdapter.submitList(item.banners)
        }
    }


}
