package app.talkto.rn

import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.views.ExpoView

/** Compose inside a React Native page: the note's words, the live words, the old pages. The parent gives it its size; it scrolls by itself. */
abstract class ComposePart(context: Context, appContext: AppContext) : ExpoView(context, appContext) {
    override val shouldUseAndroidLayout = true
    private var measureAgain = false
    private val models = ViewModelStore()
    private val compose = ComposeView(context).also { v ->
        v.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        // the activity owns it, not the page: react-native-screens takes a page off the window and puts it back, and its state must stay
        val activity = appContext.currentActivity
        if (activity is LifecycleOwner && activity is SavedStateRegistryOwner) {
            v.setViewTreeLifecycleOwner(activity); v.setViewTreeSavedStateRegistryOwner(activity)
            // its own view models, for as long as the view: from the page's fragment they came back as new ones after a page above was closed, and typed words went to the old ones
            if (activity is HasDefaultViewModelProviderFactory) v.setViewTreeViewModelStoreOwner(object : ViewModelStoreOwner, HasDefaultViewModelProviderFactory by activity { override val viewModelStore = models })
            v.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(activity.lifecycle))
        }
        addView(v)
    }

    /** Call it last in `init`: the content reads the fields of the view. */
    protected fun show(content: @Composable () -> Unit) = compose.setContent(content)

    /** Call it from OnViewDestroys; nothing else ends the composition. The view is often still on the window then and its next layout composes again, so it is emptied first: a page left behind keeps its Back handler. */
    fun dispose() { compose.setContent {}; compose.disposeComposition(); models.clear() }

    // React Native measures a view before it is on the window, and a ComposeView throws then ("Cannot locate windowRecomposer").
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (isAttachedToWindow) return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        measureAgain = true
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { if (isAttachedToWindow) super.onLayout(changed, l, t, r, b) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (measureAgain) { measureAgain = false; post { requestLayout() } } }
}
