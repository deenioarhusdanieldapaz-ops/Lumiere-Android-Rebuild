package app.lumiere.lifemanager.security

import android.view.Window
import android.view.WindowManager
import app.lumiere.lifemanager.cards.domain.CardPrivacyLevel

/**
 * FLAG_SECURE blocks screenshots and prevents the protected window from being
 * exposed in Android's recent-task snapshot. Keep it enabled while L2/L3 is active.
 */
object SensitiveWindowProtection {
    fun apply(window: Window, level: CardPrivacyLevel) {
        if (SensitiveContentAccessPolicy.requiresSecureWindow(level)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
