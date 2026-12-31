package dev.xscrollguard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.xscrollguard.detect.KickAction
import dev.xscrollguard.detect.MESSAGES_PACKAGE
import dev.xscrollguard.detect.MessagesDoor
import dev.xscrollguard.detect.ReelGate
import dev.xscrollguard.detect.ScreenDump
import dev.xscrollguard.detect.Surface
import dev.xscrollguard.detect.SurfaceDetector
import dev.xscrollguard.detect.Surfaces
import dev.xscrollguard.detect.LabelReading
import dev.xscrollguard.engine.Clocks
import dev.xscrollguard.engine.Closure
import dev.xscrollguard.engine.ClosureRule
import dev.xscrollguard.engine.DailyAllowance
import dev.xscrollguard.engine.DailyClock
import dev.xscrollguard.engine.DailyUsage
import dev.xscrollguard.engine.Decision
import dev.xscrollguard.engine.FrontApp
import dev.xscrollguard.engine.Messages
import dev.xscrollguard.engine.Now
import dev.xscrollguard.engine.NsfwApps
import dev.xscrollguard.engine.NsfwConfig
import dev.xscrollguard.engine.NsfwGate
import dev.xscrollguard.engine.RuleEngine
import dev.xscrollguard.engine.ScrollMeter
import dev.xscrollguard.engine.ScrollSample
import dev.xscrollguard.engine.SocialSettings
import dev.xscrollguard.engine.Verdict
import dev.xscrollguard.vision.Scores
import dev.xscrollguard.vision.Sensitivity
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The guard. Routes the guarded apps' accessibility events into the [RuleEngine], the
 * [Clocks] and the [NsfwGate] and executes their decisions (HOME, BACK, tab switch, overlay
 * card). Holds no rules of its own.
 */
class GuardService : AccessibilityService() {
    private val scope = MainScope()
    private val handler = Handler(Looper.getMainLooper())
    private val engine = RuleEngine()
    private val meter = ScrollMeter()
    private lateinit var store: SettingsStore
    private lateinit var strings: PackageStrings
    private lateinit var detector: SurfaceDetector
    private lateinit var door: MessagesDoor
    private lateinit var overlay: OverlayCard
    private lateinit var notifier: StatusNotifier

    /** Last activity-like window class per package, from TYPE_WINDOW_STATE_CHANGED. */
    private val windowClasses = HashMap<String, String>()
    private var lastDetectMs = 0L
    private val labels = LabelReading(System::currentTimeMillis)
    /** Reads again once a closure that waits for a second read may be confirmed. */
    private val readAgain = Runnable { frontPackage?.let { evaluate(it, force = true) } }
    private var savedCooldowns: Map<String, Long> = emptyMap()
    private var savedUsage: DailyUsage? = null
    private var savedSocialUsage: DailyUsage? = null
    private var savedWarnedOnDay: Long? = null
    private val cooldownsRestored = AtomicBoolean(false)
    private var ticking = false
    private val reelGate = ReelGate()
    /** Null until the saved usage is read, so a restart cannot overwrite it with zero. */
    private var clocks: Clocks? = null
    /** Null until read, so that nothing is closed on the default budget while the saved one loads. */
    private var social: SocialSettings? = null
    private var neverBudgeted: Set<String> = emptySet()
    private var allowance = DailyAllowance()
    private var reelPackages: Set<String> = emptySet()
    private val front = FrontApp()
    private var frontPackage by front::current
    private var notificationText: String? = null
    private var notifiedMs = 0L
    private val nsfwConfig = NsfwConfig()
    private val nsfwGate = NsfwGate(nsfwConfig)
    private var nsfw = NsfwSettings()
    private var nsfwPackages: Set<String> = emptySet()
    private var softenedPackages: Set<String> = emptySet()
    private var savedClosed: Map<String, Long> = emptyMap()
    /** Null below Android 14, which cannot picture a single window. */
    private var scanner: ScreenScanner? = null
    private var scanning = false
    private var lastScanMs = 0L
    private val scanStep = Runnable(::scanFront)
    private val goHome = Runnable { performGlobalAction(GLOBAL_ACTION_HOME) }
    /** The notification must not go on saying an app is closed once it has opened again. */
    private val closureOver = Runnable(::updateNotification)

    private val stillHere = object : Runnable {
        override fun run() {
            GuardCheck.checkSoon(this@GuardService)
            handler.postDelayed(this, STILL_HERE_MS)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // A closure that ran out while the phone slept: delayed tasks do not run on time then.
            if (intent.action == Intent.ACTION_SCREEN_ON) return updateNotification()
            strings.clear()
            handle(engine.onForeground(null, now()), null)
            stopClocks()
            stopScanning()
            frontPackage = null
            labels.onFront(null)
        }
    }

    /** An app installed or removed can change which apps are watched. */
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = watchApps()
    }

    private val tick = object : Runnable {
        override fun run() {
            ticking = false
            val pkg = currentForegroundPackage()
            handle(engine.onForeground(pkg, now()), null)
            // Content-change detection is throttled and may skip the last change; catch up here.
            // Leaving for an app we get no events from is only noticed here.
            if (pkg != null && pkg in front.listened) {
                evaluate(pkg, force = true)
            } else {
                stopClocks()
                frontPackage = null
                labels.onFront(null)
            }
            updateNotification()
            scheduleTick()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        store = SettingsStore(this)
        strings = PackageStrings(packageManager)
        detector = SurfaceDetector(strings)
        door = MessagesDoor(detector)
        overlay = OverlayCard(this)
        notifier = StatusNotifier(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            scanner = ScreenScanner(this, nsfwConfig)
        }
        val packageChanges = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        registerReceiver(packageReceiver, packageChanges)
        registerReceiver(
            screenReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) },
        )
        scope.launch {
            val warnedOnDay = store.socialWarnedOnDay.first()
            savedWarnedOnDay = warnedOnDay
            clocks = Clocks(
                DailyClock(store.reelsUsage.first()),
                DailyClock(store.socialUsage.first()),
                warnedOnDay,
            )
        }
        scope.launch {
            // Saving reel time rewrites the same file; only real setting changes matter here.
            store.settings.distinctUntilChanged().collect { settings ->
                engine.updatePolicies(settings.policies)
                allowance = settings.allowance
                reelPackages = settings.reelPackages
                nsfw = settings.nsfw
                social = settings.social
                if (cooldownsRestored.compareAndSet(false, true)) {
                    settings.cooldowns.forEach(engine::restoreCooldown)
                    savedCooldowns = settings.cooldowns
                    settings.closed.forEach(nsfwGate::restore)
                    savedClosed = settings.closed
                }
                watchApps()
                updateNotification()
            }
        }
        scope.launch { store.theme.collect { overlay.theme = it } }
        notifier.clearOff()
        GuardCheck.endQuietlyOnCrash()
        stillHere.run()
        scope.launch { store.pruneClosures(System.currentTimeMillis()) }
        GuardCheck.schedule(this)
        updateNotification()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in front.listened) return
        try {
            when (event.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                    event.className?.toString()?.takeUnless { it.startsWith("android.") }?.let { windowClasses[pkg] = it }
                    handle(engine.onForeground(pkg, now()), null)
                    // The window may not be readable yet; the tick looks again.
                    frontPackage = pkg
                    scheduleTick()
                    evaluate(pkg, force = true)
                }
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                    labels.onScroll()
                    val screens = meter.screens(sample(event))
                    handle(engine.onScroll(pkg, screens, now()), null)
                    reelGate.onScroll(event.className?.toString(), event.scrollDeltaY, event.fromIndex)
                    evaluate(pkg, force = false)
                }
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> evaluate(pkg, force = false)
                else -> Unit // guard_service.xml subscribes to the three types above only
            }
        } catch (e: Exception) {
            // Never let one odd event crash the service: Android would then mark it broken.
            Log.w(TAG, "event handling failed", e)
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        // Unbinding means the user (or the system) turned the guard off.
        StatusNotifier(this).showOff()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    /** Takes a screen dump after [delayMs], long enough to switch to X or close the shade. */
    fun armDump(delayMs: Long, fromNotification: Boolean = true) {
        if (fromNotification && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        }
        handler.postDelayed(::dumpNow, delayMs)
    }

    private fun shutdown() {
        if (instance !== this) return
        instance = null
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { unregisterReceiver(packageReceiver) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) scanner?.close()
        scanner = null
        overlay.hide()
        notifier.cancelRunning()
        scope.cancel()
    }

    /** Narrows event delivery to the guarded apps, so the service costs nothing elsewhere. */
    private fun listenTo(packages: Set<String>) {
        if (front.listenTo(packages)) {
            handler.removeCallbacks(tick)
            ticking = true
            handler.post(tick)
        }
        val info = serviceInfo ?: return
        // An empty list would mean "every app"; listen to ourselves instead when nothing is guarded.
        info.packageNames = packages.ifEmpty { setOf(packageName) }.toTypedArray()
        serviceInfo = info
    }

    /** Re-reads which apps are watched; a closed app stays watched until it opens again. */
    private fun watchApps() {
        val browsers = InstalledApps.browsers(this)
        nsfwPackages = nsfw.picked(browsers)
        softenedPackages = NsfwApps.softened(browsers)
        neverBudgeted = InstalledApps.neverBudgeted(this)
        listenTo(
            engine.guardedPackages + reelPackages + socialPackages() + nsfwPackages +
                nsfwGate.closed(now().epochMs).keys,
        )
    }

    /** The apps whose time counts on the social budget today. */
    private fun socialPackages(): Set<String> = social?.apps?.countedOn(today()).orEmpty() - neverBudgeted

    /**
     * Looks at the screen of [pkg] and applies a closure, the adult-content labels, then the social
     * budget, the reels allowance or the surface rule.
     */
    private fun evaluate(pkg: String, force: Boolean) {
        // An app behind the lock screen can still send events.
        if (!isScreenOn()) return
        val nowMs = System.currentTimeMillis()
        if (!force && nowMs - lastDetectMs < DETECT_INTERVAL_MS) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        lastDetectMs = nowMs
        frontPackage = pkg
        labels.onFront(pkg)
        scheduleTick()
        val messagesTab = door.look(pkg, A11yNode(root))

        val now = now()
        val closedUntil = nsfwGate.closedUntil(pkg, now.epochMs)
        if (closedUntil != null) {
            if (nsfwGate.maySendHome(now.epochMs)) {
                val message = Messages.nsfwStillClosed(InstalledApps.label(this, pkg), closedUntil, now)
                sendHome(CardText.of(message), leaveFullScreen = false)
            }
            return
        }
        if (pkg in nsfwPackages) {
            val label = labels.read(pkg, A11yNode(root), nsfw.reddit)
            handler.removeCallbacks(readAgain)
            if (label == LabelReading.Action.READ_AGAIN) {
                handler.postDelayed(readAgain, labels.againMs)
            } else if (label == LabelReading.Action.CLOSE) {
                nsfwGate.close(pkg, now.epochMs)
                blockNsfw(Closure(now.epochMs, pkg, ClosureRule.LABEL))
                return
            }
            startScanning()
        }

        val surface = detector.detect(pkg, windowClasses[pkg], A11yNode(root))
        val reel = surface?.takeIf { it.reel && pkg in reelPackages }
        val playing = reelGate.playing(reel)
        val budget = social?.allowance
        // A reel over a conversation is a reel, not a message screen.
        val inMessages = surface == null && door.isOpen(pkg, A11yNode(root), nowMs)
        val verdict = clocks?.observe(
            playing, pkg in socialPackages() && !inMessages, nowMs, today(), allowance, budget ?: SocialSettings().allowance,
        ) ?: Verdict.None
        persistClocks()
        if (verdict is Verdict.SocialSpent && budget != null) {
            if (messagesTab is A11yNode && clickNodeOrAncestor(messagesTab.info)) return
            val card = CardText.socialSpent(budget.inForce(today()), messagesStayOpen = pkg == MESSAGES_PACKAGE)
            sendHome(card, leaveFullScreen = verdict.whileUsing)
            return
        }
        if (verdict == Verdict.SocialClosing) return
        if (verdict == Verdict.ReelsSpent && reel != null) {
            kick(reel, reel.action, root)
            overlay.show(CardText.reelsSpent(allowance.inForce(today())))
            updateNotification()
        } else if (surface != null && !surface.reel) {
            handle(engine.onSurface(pkg, surface.id, now()), root)
        }
        if (verdict is Verdict.SocialLow) {
            overlay.show(CardText.socialLow(verdict.leftMinutes, verdict.allowedMinutes))
        }
    }

    private fun startScanning() {
        if (scanner == null || scanning) return
        scanning = true
        // Leaving and coming straight back must not ask for two pictures closer than Android allows.
        val wait = lastScanMs + nsfwConfig.recheckMs - SystemClock.uptimeMillis()
        handler.postDelayed(scanStep, wait.coerceAtLeast(0L))
    }

    private fun stopScanning() {
        handler.removeCallbacks(scanStep)
        scanning = false
        nsfwGate.forgetFlag()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) scanner?.forget()
    }

    /** One picture of the app in front; schedules the next, sooner when this one has to be confirmed. */
    private fun scanFront() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val pictures = scanner ?: return
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()
        if (pkg == null || pkg !in nsfwPackages || !isScreenOn() || nsfwGate.closedUntil(pkg, now().epochMs) != null) {
            stopScanning()
            return
        }
        lastScanMs = SystemClock.uptimeMillis()
        val sensitivity = nsfw.sensitivity
        val inBrowser = pkg in softenedPackages
        pictures.scan(root.windowId, sensitivity, inBrowser) { scores -> onScanned(pkg, sensitivity, inBrowser, scores) }
    }

    private fun onScanned(pkg: String, sensitivity: Sensitivity, inBrowser: Boolean, scores: Scores?) {
        // Stopped while the picture was being checked: the screen it shows is gone.
        if (!scanning) return
        // A picture that arrives after the app was left must not close anything.
        if (scores == null || rootInActiveWindow?.packageName?.toString() != pkg || pkg !in nsfwPackages) {
            nsfwGate.forgetFlag()
        } else {
            val read = scores.flaggedBy(sensitivity, inBrowser)
            val at = now().epochMs
            if (nsfwGate.onScan(pkg, read != null, at) && read != null) {
                blockNsfw(Closure(at, pkg, ClosureRule.of(sensitivity, inBrowser), read.part, read.score))
                return
            }
        }
        handler.removeCallbacks(scanStep)
        val delay = if (nsfwGate.confirming) {
            nsfwConfig.recheckMs
        } else {
            (lastScanMs + nsfwConfig.scanIntervalMs - SystemClock.uptimeMillis()).coerceAtLeast(nsfwConfig.recheckMs)
        }
        handler.postDelayed(scanStep, delay)
    }

    /** The gate has just closed the app of [closure]. */
    private fun blockNsfw(closure: Closure) {
        stopScanning()
        nsfwGate.maySendHome(now().epochMs)
        val minutes = (nsfwConfig.closedMs / 60_000L).toInt()
        val label = InstalledApps.label(this, closure.packageName)
        val fromPicture = closure.rule != ClosureRule.LABEL
        sendHome(CardText.nsfwBlocked(label, fromPicture, minutes), leaveFullScreen = true)
        scope.launch { store.addClosure(closure) }
    }

    /**
     * [leaveFullScreen] presses BACK first: leaving Chrome while a video is full screen moves the video
     * into a floating window that keeps playing, and BACK ends full screen. Only for a block that falls
     * on an app in use: in one merely opened again, BACK would walk a browser back a page or close its tab.
     */
    private fun sendHome(card: CardText, leaveFullScreen: Boolean) {
        stopClocks()
        handler.removeCallbacks(goHome)
        if (leaveFullScreen) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            handler.postDelayed(goHome, LEAVE_FULL_SCREEN_MS)
        } else {
            goHome.run()
        }
        overlay.show(card)
        updateNotification()
    }

    private fun persistClosed() {
        val current = nsfwGate.closed(now().epochMs)
        if (current == savedClosed) return
        savedClosed = current
        scope.launch { store.saveClosed(current) }
    }

    private fun stopClocks() {
        reelGate.playing(null)
        door.left()
        clocks?.observe(
            false, false, System.currentTimeMillis(), today(), allowance,
            social?.allowance ?: SocialSettings().allowance,
        )
        persistClocks()
    }

    private fun persistClocks() {
        val clocks = clocks ?: return
        val usage = clocks.reels.usage
        if (usage != savedUsage) {
            savedUsage = usage
            scope.launch { store.saveReelsUsage(usage) }
        }
        val socialUsage = clocks.social.usage
        val warnedOnDay = clocks.warnedOnDay
        if (socialUsage != savedSocialUsage || warnedOnDay != savedWarnedOnDay) {
            savedSocialUsage = socialUsage
            savedWarnedOnDay = warnedOnDay
            scope.launch { store.saveSocialUsage(socialUsage, warnedOnDay) }
        }
    }

    private fun handle(decision: Decision, root: AccessibilityNodeInfo?) {
        when (decision) {
            Decision.None -> return
            is Decision.GoHome -> performGlobalAction(GLOBAL_ACTION_HOME)
            is Decision.LeaveSurface -> Surfaces.byId(decision.surfaceId)?.let { kick(it, it.action, root) }
        }
        Messages.card(decision, now()) { id -> Surfaces.byId(id)?.label ?: id }?.let { overlay.show(CardText.of(it)) }
        persistCooldowns()
        updateNotification()
    }

    private fun kick(surface: Surface, action: KickAction, root: AccessibilityNodeInfo?) {
        when (action) {
            KickAction.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            KickAction.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
            is KickAction.Click -> {
                val target = (detector.find(action.target, surface.packageName, root?.let(::A11yNode)) as? A11yNode)?.info
                if (target == null || !clickNodeOrAncestor(target)) kick(surface, action.fallback, root)
            }
        }
    }

    private fun clickNodeOrAncestor(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        repeat(MAX_CLICK_CLIMB) {
            val n = current ?: return false
            if (n.isClickable) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            current = n.parent
        }
        return false
    }

    private fun sample(event: AccessibilityEvent): ScrollSample {
        val source = event.source
        val bounds = android.graphics.Rect()
        source?.getBoundsInScreen(bounds)
        return ScrollSample(
            deltaXPx = event.scrollDeltaX,
            deltaYPx = event.scrollDeltaY,
            fromIndex = event.fromIndex,
            toIndex = event.toIndex,
            sourceKey = "${source?.viewIdResourceName}|${event.className}|${bounds.left}",
            sourceHeightPx = bounds.height(),
            screenHeightPx = screenHeightPx(),
        )
    }

    private fun screenHeightPx(): Int {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds.height()
        } else {
            resources.displayMetrics.heightPixels
        }
    }

    /** The package in front, or null when the screen is off. Unknown keeps the last known one. */
    private fun currentForegroundPackage(): String? =
        front.look(rootInActiveWindow?.packageName?.toString(), isScreenOn())

    private fun isScreenOn() = getSystemService(PowerManager::class.java).isInteractive

    private fun today() = LocalDate.now().toEpochDay()

    /**
     * Ticks while a listened app is in front, so the clocks and windows advance without events, and
     * while [front] still has to look. Reel and social apps tick fast so that time stops counting soon
     * after the app is left.
     */
    private fun scheduleTick() {
        if (ticking || !front.lookAgain) return
        ticking = true
        val app = frontPackage
        val fast = app == null || app in reelPackages || app in socialPackages()
        handler.postDelayed(tick, if (fast) CLOCK_TICK_MS else TICK_MS)
    }

    private fun persistCooldowns() {
        val current = engine.cooldowns()
        if (current == savedCooldowns) return
        savedCooldowns = current
        scope.launch { store.saveCooldowns(current) }
    }

    private fun updateNotification() {
        // Every change to what is closed, a closure running out included, passes through here.
        persistClosed()
        val now = now()
        val usage = clocks?.reels?.usage?.on(today())
        val reelsLine = usage?.takeIf { reelPackages.isNotEmpty() }
            ?.let { Messages.reelsStatusLine(it, allowance.inForce(it.day)) }
        val budget = social?.allowance
        val socialLine = clocks?.social?.usage?.on(today())
            ?.takeIf { budget != null && socialPackages().isNotEmpty() }
            ?.let { Messages.socialStatusLine(it, budget!!.inForce(it.day)) }
        val lines = listOfNotNull(socialLine, reelsLine) +
            engine.guardedPackages.mapNotNull { engine.status(it, now) }.map { Messages.statusLine(it, now) } +
            nsfwGate.closed(now.epochMs).map { (pkg, until) ->
                Messages.nsfwStatusLine(InstalledApps.label(this, pkg), until, now)
            }
        handler.removeCallbacks(closureOver)
        nsfwGate.closed(now.epochMs).values.minOrNull()?.let { handler.postDelayed(closureOver, it - now.epochMs) }
        val text = lines.ifEmpty { listOf("No app guarded") }.joinToString(" · ")
        // Re-post unchanged text once a minute in case the user swiped it away.
        if (text == notificationText && now.epochMs - notifiedMs in 0 until 60_000L) return
        notificationText = text
        notifiedMs = now.epochMs
        notifier.showRunning(text)
    }

    private fun dumpNow() {
        try {
            val root = rootInActiveWindow
            val pkg = root?.packageName?.toString()
            val stamp = LocalDateTime.now()
            val name = "dump-${pkg ?: "unknown"}-${stamp.format(FILE_STAMP)}"
            fun write(fileName: String, node: AccessibilityNodeInfo?, windowClass: String?): File {
                val text = ScreenDump.render(
                    packageName = pkg,
                    windowClass = windowClass,
                    takenAt = stamp.toString(),
                    root = node?.let(::A11yNode),
                    strings = strings,
                )
                return File(dumpDir(this), fileName).apply { writeText(text) }
            }
            val file = write("$name.txt", root, pkg?.let(windowClasses::get))
            // A dialog is a window of its own: the page under it is in another file. The one window
            // class known is the last to come up, so those files are given none.
            windows.mapNotNull { it.root }
                .filter { it.packageName?.toString() == pkg && it.windowId != root?.windowId }
                .forEachIndexed { i, under -> write("$name-window${i + 2}.txt", under, windowClass = null) }
            lastDumpPath = file.absolutePath
            overlay.show(CardText("Screen dumped", file.name))
        } catch (e: Exception) {
            Log.w(TAG, "dump failed", e)
            overlay.show(CardText("Dump failed", e.message))
        }
    }

    private fun now(): Now {
        val t = ZonedDateTime.now()
        return Now(t.toInstant().toEpochMilli(), t.hour * 60 + t.minute)
    }

    companion object {
        private const val TAG = "XsgGuard"
        private const val TICK_MS = 5_000L
        private const val CLOCK_TICK_MS = 1_000L
        private const val DETECT_INTERVAL_MS = 600L
        private const val MAX_CLICK_CLIMB = 6
        /** Well under the minute after which [GuardCheck.checkSoon] would check. */
        private const val STILL_HERE_MS = 30_000L
        /** Time an app gets to act on BACK before HOME. */
        private const val LEAVE_FULL_SCREEN_MS = 600L
        private val FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** The running service, if enabled. Same process as the settings screen. */
        @Volatile
        var instance: GuardService? = null
            private set

        @Volatile
        var lastDumpPath: String? = null
            private set

        /** Dumps land here; `adb pull` reads it without root (see README). */
        fun dumpDir(context: Context): File =
            File(context.getExternalFilesDir(null), "dumps").apply { mkdirs() }
    }
}
