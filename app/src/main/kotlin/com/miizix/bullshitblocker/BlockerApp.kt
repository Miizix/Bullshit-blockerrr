package com.miizix.bullshitblocker

import android.app.Application
import com.miizix.bullshitblocker.data.BlockerStore

class BlockerApp : Application() {
    /** Shared by the service and the UI, which live in the same process. */
    val store by lazy { BlockerStore(this) }
}
