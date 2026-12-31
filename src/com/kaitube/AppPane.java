package com.kaitube;

import android.content.Intent;
import android.view.View;

/**
 * Base class for Single-Activity in-window panes hosted inside MainActivity's pane stack.
 * Eliminates Activity window switches, status-bar jumps, and Mini Player surface detach/blink.
 */
public abstract class AppPane {

    protected final MainActivity act;
    protected final Intent args;
    private View rootView;
    protected boolean destroyed = false;

    protected AppPane(MainActivity act, Intent args) {
        this.act = act;
        this.args = args != null ? args : new Intent();
    }

    public abstract View onCreateView();

    public View getRootView() {
        return rootView;
    }

    final void attachRootView(View v) {
        this.rootView = v;
    }

    public void onResume() {}

    public void onPause() {}

    public void onDestroy() {
        destroyed = true;
    }

    /** Return true if the pane consumed the back event internally. */
    public boolean onBackPressed() {
        return false;
    }

    /** Return true if the pane handled this activity result. */
    public boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        return false;
    }

    protected final boolean isPaneDead() {
        return destroyed || act == null || act.isFinishing() || act.isDestroyed();
    }

    protected final void closeSelf() {
        if (act != null && !act.isFinishing()) {
            act.popPane(this);
        }
    }
}
