package app.envylist

import android.app.Application
import android.content.Context
import app.envylist.data.AppDatabase
import app.envylist.data.SettingsRepository
import app.envylist.data.TaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import app.envylist.work.DailyQuestWorker
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = AppDatabase.create(context)
    val settings = SettingsRepository(context)
    val repository = TaskRepository(context, database, settings, scope)
}

class EnvylistApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Daily quests: draw today's (if not yet) and plan the draw after the next midnight.
        container.scope.launch { container.repository.ensureQuests() }
        DailyQuestWorker.schedule(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as EnvylistApp).container
