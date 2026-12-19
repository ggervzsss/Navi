package dev.navi

import android.content.Intent
import android.os.Bundle
import android.content.Context
import android.view.View
import kotlinx.coroutines.flow.first
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import dev.navi.setup.SetupActivity
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Private, short-lived foreground window launched only from the unlocked Quick Settings tile. */
class RecoveryActivity : ComponentActivity() {
    class RecoveryModel : ViewModel() {
        var result: Deferred<Boolean>? = null
            private set

        fun start(app: NaviApp) {
            if (result == null) result = viewModelScope.async { app.restoreFromTile() }
        }
    }

    private val model by viewModels<RecoveryModel>()

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppTheme())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFinishOnTouchOutside(false)
        setContentView(R.layout.recovery)
        findViewById<TextView>(R.id.status).text = getString(R.string.reconnecting, getString(R.string.app_name))
        lifecycleScope.launch {
            if (!(application as NaviApp).settings.settings.first().reduceMotion &&
                android.animation.ValueAnimator.areAnimatorsEnabled()) {
                findViewById<ProgressBar>(R.id.progress).visibility = View.VISIBLE
            }
        }
        // A rotation keeps the same request. Process recreation must not start another one.
        if (savedInstanceState == null) model.start(application as NaviApp)
        lifecycleScope.launch {
            if (model.result?.await() != true && !isFinishing) {
                startActivity(Intent(this@RecoveryActivity, SetupActivity::class.java)
                    .setAction(SetupActivity.FROM_TILE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }
            finishAndRemoveTask()
        }
    }
}
