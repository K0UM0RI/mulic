package com.metrolist.android.mulic.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.metrolist.android.widget.InstalledWidgetCache
import com.metrolist.android.widget.MetrolistWidgetManager
import com.metrolist.android.widget.refreshPlayerWidgets
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

abstract class MulicWidgetReceiver :
    AppWidgetProvider(),
    KoinComponent {
    private val widgetManager: MetrolistWidgetManager by inject()

    override fun onEnabled(context: Context) = InstalledWidgetCache.invalidate()

    override fun onDisabled(context: Context) = InstalledWidgetCache.invalidate()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        InstalledWidgetCache.invalidate()
        refresh(context)
    }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) = InstalledWidgetCache.invalidate()

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) = refresh(context)

    private fun refresh(context: Context) = refreshPlayerWidgets(context, "Mulic") { widgetManager.updateIdleMulicWidgets() }
}

class MulicMiniWidgetReceiver : MulicWidgetReceiver()

class MulicCoverWidgetReceiver : MulicWidgetReceiver()

class MulicDotWidgetReceiver : MulicWidgetReceiver()
