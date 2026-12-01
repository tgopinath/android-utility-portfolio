package com.yourstudio.timetools.alarm

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.designsystem.theme.PortfolioTheme

/** Full-screen ringing alarm, shown over the lock screen. The sound comes from the alarm notification. */
class AlarmRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra(AlarmReceiver.EXTRA_ID, -1)
        val label = intent.getStringExtra(AlarmReceiver.EXTRA_LABEL).orEmpty()
        val time = intent.getStringExtra(AlarmReceiver.EXTRA_TIME).orEmpty()
        val snooze = intent.getIntExtra(AlarmReceiver.EXTRA_SNOOZE, 10)
        setContent { PortfolioTheme { Ring(label, time, snooze, onSnooze = { send(AlarmReceiver.ACTION_SNOOZE, id) }, onDismiss = { send(AlarmReceiver.ACTION_DISMISS, id) }) } }
    }

    private fun send(action: String, id: Long) {
        sendBroadcast(Intent(this, AlarmReceiver::class.java).setAction(action).putExtra(AlarmReceiver.EXTRA_ID, id))
        finish()
    }
}

@Composable
private fun Ring(label: String, time: String, snoozeMin: Int, onSnooze: () -> Unit, onDismiss: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(time, style = MaterialTheme.typography.displaySmall.merge(NumericStyle).copy(fontSize = 72.sp), color = Portfolio.colors.textPrimary)
        Text(label, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        PrimaryButton("Dismiss", onDismiss)
        SecondaryButton("Snooze $snoozeMin min", onSnooze, Modifier.padding(top = 4.dp))
    }
}
