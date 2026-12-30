package dev.ninomae.home

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import androidx.core.content.IntentCompat

/**
 * Opens two apps side by side. Android only opens an app beside the one that asks for it, and home can't be half of a
 * split screen, so this blank screen asks: the second app opens beside it, then the first opens in its place.
 */
class SplitActivity : Activity() {
    companion object {
        private const val FIRST = "first"
        private const val SECOND = "second"

        fun open(ctx: Context, first: ComponentName, second: ComponentName) = ctx.startActivity(
            Intent(ctx, SplitActivity::class.java).putExtra(FIRST, first).putExtra(SECOND, second)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
    }

    private val later = Handler(Looper.getMainLooper())
    private var asked = false
    private var done = false

    override fun onEnterAnimationComplete() = ask()

    override fun onResume() {
        super.onResume()
        // In case Android skips the animation and never says it's complete.
        later.postDelayed({ ask() }, 350)
    }

    private fun ask() {
        if (asked || isFinishing) return
        asked = true
        start(SECOND, Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        // No split screen on this phone, or not for that app: the first still opens.
        later.postDelayed({ finishUp() }, 1500)
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        if (isInMultiWindowMode) later.postDelayed({ finishUp() }, 150)
    }

    private fun finishUp() {
        if (done) return
        done = true
        start(FIRST, 0)
        finish()
    }

    private fun start(which: String, flags: Int) {
        val app = IntentCompat.getParcelableExtra(intent, which, ComponentName::class.java) ?: return
        runCatching {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or flags))
        }
    }

    override fun onDestroy() {
        later.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
