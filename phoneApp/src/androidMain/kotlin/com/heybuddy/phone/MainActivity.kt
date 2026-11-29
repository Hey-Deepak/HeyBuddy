package com.heybuddy.phone

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.heybuddy.phone.data.PairMethod
import com.heybuddy.phone.data.PairingInbox
import com.heybuddy.phone.platform.GoogleCodeScanner
import com.heybuddy.phone.ui.main.App
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {

    private val pairingInbox: PairingInbox by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        // A recreated activity already handled its link.
        if (savedInstanceState == null) openPairingLink(intent)

        val qrScanner = GoogleCodeScanner(this)
        setContent {
            App(qrScanner = qrScanner)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openPairingLink(intent)
    }

    private fun openPairingLink(intent: Intent?) {
        intent?.dataString?.let { link -> pairingInbox.offer(link, PairMethod.Link) }
    }
}
