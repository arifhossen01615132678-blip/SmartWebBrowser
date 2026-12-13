package com.smart.webbrowser

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import okhttp3.OkHttpClient

object SmartVideoPlayer {

    @SuppressLint("UnsafeOptInUsageError")
    fun play(activity: Activity, video: DetectedVideo) {
        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(R.layout.layout_next_player)

        val okHttp = OkHttpClient.Builder().addInterceptor { chain ->
            val b = chain.request().newBuilder()
            if (video.referer.isNotEmpty()) b.header("Referer", video.referer)
            if (video.userAgent.isNotEmpty()) b.header("User-Agent", video.userAgent)
            if (video.cookies.isNotEmpty()) b.header("Cookie", video.cookies)
            chain.proceed(b.build())
        }.build()

        val rf = NextRenderersFactory(activity).setEnableDecoderFallback(true)
        val player = ExoPlayer.Builder(activity, rf)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(okHttp)))
            .build()
        dialog.findViewById<PlayerView>(R.id.nextPlayerView).player = player
        player.setMediaItem(MediaItem.fromUri(Uri.parse(video.url)))
        player.prepare(); player.play()
        bindControls(activity, dialog, player, video.title)
        dialog.setOnDismissListener { player.release() }
        dialog.show()
    }
        @SuppressLint("UnsafeOptInUsageError")
    private fun bindControls(activity: Activity, dialog: Dialog, player: ExoPlayer, title: String) {
        val pv = dialog.findViewById<PlayerView>(R.id.nextPlayerView)
        val overlay = dialog.findViewById<View>(R.id.playerControlsOverlay)
        val tvTime = dialog.findViewById<TextView>(R.id.tvPlayerTime)
        val seekBar = dialog.findViewById<SeekBar>(R.id.playerSeekBar)
        val btnPlay = dialog.findViewById<ImageButton>(R.id.btnPlayerPlayPause)
        var locked = false; var speedIdx = 0; val speeds = listOf(1.0f, 1.25f, 1.5f, 2.0f, 0.75f)

        dialog.findViewById<TextView>(R.id.tvPlayerTitle).text = title
        dialog.findViewById<View>(R.id.btnPlayerBack).setOnClickListener { dialog.dismiss() }
        pv.setOnClickListener { if (!locked) overlay.visibility = if (overlay.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        btnPlay.setOnClickListener {
            if (player.isPlaying) { player.pause(); btnPlay.setImageResource(android.R.drawable.ic_media_play) }
            else { player.play(); btnPlay.setImageResource(android.R.drawable.ic_media_pause) }
        }
        dialog.findViewById<TextView>(R.id.btnPlLock).setOnClickListener { locked = !locked; Toast.makeText(activity, if (locked) "Locked" else "Unlocked", Toast.LENGTH_SHORT).show() }
        dialog.findViewById<View>(R.id.btnPlRotate).setOnClickListener {
            activity.requestedOrientation = if (activity.resources.configuration.orientation == 2) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        dialog.findViewById<TextView>(R.id.btnPlAspect).setOnClickListener {
            pv.resizeMode = if (pv.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        dialog.findViewById<TextView>(R.id.btnPlLoop).setOnClickListener {
            player.repeatMode = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
            Toast.makeText(activity, if (player.repeatMode == Player.REPEAT_MODE_ONE) "Loop ON" else "Loop OFF", Toast.LENGTH_SHORT).show()
        }
        dialog.findViewById<View>(R.id.btnPlPip).setOnClickListener { if (Build.VERSION.SDK_INT >= 26) activity.enterPictureInPictureMode() }
        dialog.findViewById<TextView>(R.id.btnPlSpeed).setOnClickListener { v ->
            speedIdx = (speedIdx + 1) % speeds.size; player.setPlaybackSpeed(speeds[speedIdx]); (v as TextView).text = "${speeds[speedIdx]}x"
        }
        dialog.findViewById<View>(R.id.btnPlayerPrev).setOnClickListener { player.seekTo((player.currentPosition - 10000).coerceAtLeast(0)) }
        dialog.findViewById<View>(R.id.btnPlayerNext).setOnClickListener { player.seekTo(player.currentPosition + 10000) }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) player.seekTo(p.toLong()) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        val h = Handler(Looper.getMainLooper())
        h.post(object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val dur = player.duration.coerceAtLeast(1L); val cur = player.currentPosition
                seekBar.max = dur.toInt(); seekBar.progress = cur.toInt()
                tvTime.text = String.format("%02d:%02d / %02d:%02d", cur / 60000, (cur / 1000) % 60, dur / 60000, (dur / 1000) % 60)
                h.postDelayed(this, 500)
            }
        })
    }

}
