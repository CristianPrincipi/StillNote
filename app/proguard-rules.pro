# Glance creates the widget's ActionCallbacks (CompleteTask) by reflection, through their
# no-argument constructor. Glance's own rule keeps the classes but not that constructor, so R8
# dropped it and ticking a task on the widget failed in release builds.
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}

# Glance tells widgets apart by their GlanceAppWidget's class name: updateAll() redraws every
# widget whose receiver names that class. R8 merged TodayWidget and ProjectWidget into one class,
# so redrawing the Today widgets drew Today on the Project widgets too. Keep each one whole.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget
