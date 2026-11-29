package io.github.tianli0.switchtether

import android.os.Bundle
import io.github.tianli0.switchtether.ui.PageRoot
import io.github.tianli0.switchtether.ui.nav.Route

/**
 * `android:manageSpaceActivity`: the "Manage space" button of the app's storage page in system
 * Settings opens Downloads & storage (downloaded files, preview cache), paired or not.
 */
class ManageSpaceActivity : AppActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setAppContent { PageRoot(Route.Downloads, requirePairing = false) }
    }
}
