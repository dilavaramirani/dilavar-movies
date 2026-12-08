package com.sitedeck.app

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

/**
 * Streaming-style grid adapter: every site renders as an app-like tile
 * (gradient "icon", big letter, name bar) that is D-Pad focusable on TV.
 */
class SiteCardAdapter(
    private val onOpen: (Site) -> Unit,
    private val tvMode: Boolean
) : RecyclerView.Adapter<SiteCardAdapter.VH>() {

    private val items = mutableListOf<Site>()

    fun setItems(newItems: List<Site>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tile: View = v.findViewById(R.id.cardTile)
        val letter: TextView = v.findViewById(R.id.tvLetter)
        val name: TextView = v.findViewById(R.id.tvSiteName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_site_card, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val site = items[position]
        holder.letter.text = site.name.trim().take(1).uppercase().ifEmpty { "▶" }
        holder.name.text = "▶ ${site.name}"

        // Per-site gradient "app icon"
        val colors = PALETTE[position % PALETTE.size]
        val density = holder.tile.resources.displayMetrics.density
        val gd = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadius = 18f * density
        }
        holder.tile.background = gd

        holder.tile.isFocusable = true
        holder.tile.isClickable = true
        // Click MUST be on the tile itself — it is the clickable child that consumes taps.
        holder.tile.setOnClickListener { onOpen(site) }
        holder.itemView.setOnClickListener { onOpen(site) }
        holder.itemView.setOnFocusChangeListener { _, focused ->
            holder.tile.animate().scaleX(if (focused) 1.08f else 1f)
                .scaleY(if (focused) 1.08f else 1f)
                .setDuration(120).start()
            holder.tile.foreground =
                if (focused) ContextCompat.getDrawable(holder.tile.context, R.drawable.bg_focus_ring)
                else null
        }
    }

    companion object {
        private val PALETTE = arrayOf(
            intArrayOf(0xFF1F6FEB.toInt(), 0xFF0A2540.toInt()),
            intArrayOf(0xFF7C4DFF.toInt(), 0xFF311B92.toInt()),
            intArrayOf(0xFFE53935.toInt(), 0xFF7A1B1B.toInt()),
            intArrayOf(0xFF00BFA5.toInt(), 0xFF004D40.toInt()),
            intArrayOf(0xFFFFB300.toInt(), 0xFF5D4037.toInt()),
            intArrayOf(0xFF2979FF.toInt(), 0xFF1A237E.toInt()),
            intArrayOf(0xFFF50057.toInt(), 0xFF880E4F.toInt()),
            intArrayOf(0xFF64DD17.toInt(), 0xFF1B5E20.toInt())
        )
    }
}
