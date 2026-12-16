package dev.navi

import android.content.Intent
import android.os.Bundle
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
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
            if (result == null) result = viewModelScope.async { app.recovery().run() }
        }
    }

    private val model by viewModels<RecoveryModel>()

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(newBase.withAppTheme())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFinishOnTouchOutside(false)
        val padding = (20 * resources.displayMetrics.density).toInt()
        setContentView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(ProgressBar(context), padding * 2, padding * 2)
            addView(TextView(context).apply {
                text = getString(R.string.reconnecting, getString(R.string.app_name))
                textSize = 16f
                setPadding(padding, 0, 0, 0)
            }, WRAP_CONTENT, WRAP_CONTENT)
        })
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
