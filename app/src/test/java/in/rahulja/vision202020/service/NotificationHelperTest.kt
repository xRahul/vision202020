package `in`.rahulja.vision202020.service
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import `in`.rahulja.vision202020.app.AppNavigation
import `in`.rahulja.vision202020.domain.ideas.BreakIdeaId
import `in`.rahulja.vision202020.domain.port.NotificationChannels
import `in`.rahulja.vision202020.domain.settings.UserPreferences
import `in`.rahulja.vision202020.domain.timer.BreakKind
import `in`.rahulja.vision202020.domain.timer.TimeFormatter
import `in`.rahulja.vision202020.domain.timer.TimerStatus
import `in`.rahulja.vision202020.platform.notification.NotificationHelper
import `in`.rahulja.vision202020.ui.breakui.BreakActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class NotificationHelperTest {

    private lateinit var context: Context
    private lateinit var notificationHelper: NotificationHelper
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationHelper = NotificationHelper(context, AppNavigation(context))
    }

    @Test
    fun testNotificationChannelsCreated() {
        notificationHelper.createChannels()

        val timerChannel = notificationManager.getNotificationChannel(NotificationChannels.TIMER)
        val breakChannel = notificationManager.getNotificationChannel(NotificationChannels.BREAK)

        assertNotNull("Timer channel must exist", timerChannel)
        assertNotNull("Break channel must exist", breakChannel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, timerChannel.importance)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, breakChannel.importance)
    }

    @Test
    fun testBuildOngoingNotificationWorkingState() {
        notificationHelper.createChannels()
        val status = TimerStatus.Working(
            remainingSeconds = 1195,
            elapsedSeconds = 5,
            totalSeconds = 1200
        )

        val notification = notificationHelper.buildTimerNotification(status)
        assertNotNull(notification)
        assertEquals(NotificationChannels.TIMER, notification.channelId)
        val actions = notification.actions
        assertNotNull(actions)
        // Working state should have Pause, Take Break, Reset, Stop
        assertEquals(4, actions.size)
        assertEquals("Pause", actions[0].title.toString())
        assertEquals("Rest Now", actions[1].title.toString())
        assertEquals("Reset", actions[2].title.toString())
        assertEquals("Stop", actions[3].title.toString())
    }

    @Test
    fun testBuildNotificationIdleStateHasStartAction() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildTimerNotification(TimerStatus.Idle)
        assertNotNull(notification)
        val actions = notification.actions
        assertNotNull(actions)
        assertEquals(1, actions.size)
        assertEquals("Start", actions[0].title.toString())
    }

    private val breakStatus = TimerStatus.RestBreak(remainingSeconds = 15, totalSeconds = 20, breakStartedTimestampMs = 1000L)

    @Test
    fun strictBreakAlertHasOnlySnoozeAction() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildBreakAlertNotification(
            breakStatus,
            UserPreferences(strictMode = true)
        )
        val titles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("Snooze 5m"), titles)
    }

    @Test
    fun nonStrictBreakAlertHasLookedAwayAndSnooze() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildBreakAlertNotification(
            breakStatus,
            UserPreferences(strictMode = false)
        )
        val titles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("I Looked Away", "Snooze 5m"), titles)
    }

    @Test
    fun strictTimerNotificationDuringBreakHasOnlySnooze() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildTimerNotification(breakStatus, 5, strictMode = true)
        val titles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("Snooze 5m"), titles)
    }

    @Test
    fun nonStrictTimerNotificationDuringBreakKeepsStop() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildTimerNotification(breakStatus, 5, strictMode = false)
        val titles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("I Looked Away", "Snooze 5m", "Stop"), titles)
    }

    private val longBreakStatus = TimerStatus.RestBreak(
        remainingSeconds = 300,
        totalSeconds = 300,
        breakStartedTimestampMs = 1000L,
        kind = BreakKind.LONG,
        ideaId = BreakIdeaId.LONG_LOOK_FAR
    )

    @Test
    fun longBreakTimerNotificationUsesLongCopyAndDoneAction() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildTimerNotification(longBreakStatus, 5, strictMode = false)
        assertEquals("Long Break Time", notification.extras.getString("android.title"))
        assertEquals("Rest your eyes: 05:00 left", notification.extras.getString("android.text"))
        val titles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("Done", "Snooze 5m", "Stop"), titles)
    }

    @Test
    fun strictLongBreakAlertUsesLongCopyAndOnlySnooze() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildBreakAlertNotification(
            longBreakStatus,
            UserPreferences(strictMode = true)
        )
        assertEquals("Time for a Long Break", notification.extras.getString("android.title"))
        assertEquals("Rest your eyes: 05:00 left", notification.extras.getString("android.text"))
        assertEquals("Step away and rest your eyes.", notification.extras.getString("android.subText"))
        val titles = notification.actions.map { it.title.toString() }
        assertEquals(listOf("Snooze 5m"), titles)
    }

    @Test
    fun breakAlertOpensBreakScreenWhenTapped() {
        notificationHelper.createChannels()
        val notification = notificationHelper.buildBreakAlertNotification(breakStatus, UserPreferences())
        val contentIntent = notification.contentIntent
        assertNotNull("break alert must have a tap destination", contentIntent)
        val saved = shadowOf(contentIntent).savedIntent
        assertEquals(BreakActivity::class.java.name, saved.component?.className)
    }

    @Test
    fun breakAlertCountsDownWithChronometerInsteadOfProgress() {
        notificationHelper.createChannels()
        val before = System.currentTimeMillis()
        val notification = notificationHelper.buildBreakAlertNotification(breakStatus, UserPreferences())

        assertTrue(notification.extras.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(notification.extras.getBoolean(android.app.Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertTrue(notification.`when` >= before + 15_000L)
        assertEquals(0, notification.extras.getInt(android.app.Notification.EXTRA_PROGRESS_MAX))
    }

    @Test
    fun testFormatTime() {
        assertEquals("20:00", TimeFormatter.format(1200))
        assertEquals("00:20", TimeFormatter.format(20))
        assertEquals("05:09", TimeFormatter.format(309))
    }
}
