package com.example

import com.example.model.ActivityKind
import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.overlay.DeliveryDecision
import com.example.overlay.DeliveryNotificationInput
import com.example.overlay.DeliveryTracker
import com.example.state.buildDemoDeliveryData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DeliveryTrackerTest {

    @Before
    fun setUp() {
        DeliveryTracker.resetForTest()
    }

    @Test
    fun check1_demoCentreHasSingleDeliveryButtonAndUnifiedCardData() {
        val deliveryDemos = NovaData.DEMOS.filter { NovaData.demoKind(it.id) == ActivityKind.DELIVERY }
        assertEquals(1, deliveryDemos.size)
        val demo = deliveryDemos.first()
        assertEquals("delivery", demo.id)
        assertEquals("Delivery", demo.title)
        assertEquals("Food, grocery or parcel on the way", demo.subtitle)
        assertTrue(NovaData.DEMOS.none { it.title == "Food delivery" || it.title == "Groceries" || it.title == "Parcel" })
        // Activities list keeps single "Delivery tracking" switch
        val deliveryActivities = NovaData.ACTIVITY_ITEMS.filter { it.kind == ActivityKind.DELIVERY }
        assertEquals(1, deliveryActivities.size)
        assertEquals("Delivery tracking", deliveryActivities.first().title)

        // Demo feeds the exact same ActivityData fields used by live orders
        val demoData = buildDemoDeliveryData(step = 2, progress = 0.25f)
        assertNotNull(demoData.realAppName)
        assertNotNull(demoData.realDeliveryTitle)
        assertNotNull(demoData.realDeliveryEta)
        assertEquals(3, demoData.realDeliveryStep)
        assertEquals(0.75f, demoData.realDeliveryProgress)
    }

    @Test
    fun check2_listedAppNotificationPickedUpArrivingIn12MinsMapsToStep3And12Mins() {
        val settings = NovaSettings()
        val input = DeliveryNotificationInput(
            sbnKey = "0|com.application.zomato|101|null|10001",
            packageName = "com.application.zomato",
            appLabel = "Zomato",
            title = "Order picked up",
            body = "Order picked up. Arriving in 12 mins",
            isOngoing = false,
            actionTitles = listOf("Call rider")
        )
        val decision = DeliveryTracker.evaluateNotification(input, settings)
        assertTrue("Expected Accept, got $decision", decision is DeliveryDecision.Accept)
        val parsed = (decision as DeliveryDecision.Accept).parsed
        assertEquals(3, parsed.step)
        assertEquals("12 mins", parsed.etaText)
        assertEquals(12, parsed.etaMinutes)
        assertEquals(0.75f, parsed.progress)
        assertFalse(parsed.isDelivered)
        assertEquals(listOf("Call rider"), parsed.actionTitles)
    }

    @Test
    fun check3_promotionFlat50OffNeverShows() {
        val settings = NovaSettings(allowedPackages = setOf("com.application.zomato"))
        val plainPromo = DeliveryNotificationInput(
            sbnKey = "0|com.application.zomato|201|null|10001",
            packageName = "com.application.zomato",
            appLabel = "Zomato",
            title = "Hungry?",
            body = "Flat 50% off on pizza",
            isOngoing = false
        )
        val ongoingPromo = plainPromo.copy(isOngoing = true)
        assertEquals(DeliveryDecision.RejectPromo, DeliveryTracker.evaluateNotification(plainPromo, settings))
        assertEquals(DeliveryDecision.RejectPromo, DeliveryTracker.evaluateNotification(ongoingPromo, settings))
    }

    @Test
    fun check4_switchingAppOffInDeliveryAppsStopsItsNotifications() {
        val settingsOn = NovaSettings()
        val input = DeliveryNotificationInput(
            sbnKey = "0|in.swiggy.android|301|null|10002",
            packageName = "in.swiggy.android",
            appLabel = "Swiggy",
            title = "Order picked up",
            body = "Rider is on the way. 10 mins",
            isOngoing = true
        )
        val accepted = DeliveryTracker.evaluateNotification(input, settingsOn) as DeliveryDecision.Accept
        DeliveryTracker.upsertOrder(accepted.parsed, null, null, nowElapsedMs = 1_000L)
        assertEquals(1, DeliveryTracker.activeOrderCount())

        val settingsOff = settingsOn.copy(deliveryDisabledPackages = setOf("in.swiggy.android"))
        assertEquals(DeliveryDecision.RejectDisabled, DeliveryTracker.evaluateNotification(input, settingsOff))
        val remaining = DeliveryTracker.pruneForSettings(settingsOff, nowElapsedMs = 2_000L)
        assertNull(remaining)
        assertEquals(0, DeliveryTracker.activeOrderCount())
    }

    @Test
    fun check5_deliveredShowsFor5SecondsThenRemoves() {
        val settings = NovaSettings()
        val deliveredInput = DeliveryNotificationInput(
            sbnKey = "0|com.grofers.customerapp|401|null|10003",
            packageName = "com.grofers.customerapp",
            appLabel = "Blinkit",
            title = "Order delivered",
            body = "Delivered at your door",
            isOngoing = false
        )
        val decision = DeliveryTracker.evaluateNotification(deliveredInput, settings) as DeliveryDecision.Accept
        assertTrue(decision.parsed.isDelivered)
        assertEquals("Delivered", decision.parsed.statusTitle)

        val (primaryAt0, _) = DeliveryTracker.upsertOrder(decision.parsed, null, null, nowElapsedMs = 10_000L)
        assertNotNull(primaryAt0)
        assertEquals("Delivered", primaryAt0!!.toActivityData().realDeliveryTitle)
        assertEquals(15_000L, primaryAt0.toActivityData().realDeliveryRemoveAtElapsedMs)

        // Still shown just before 5 seconds (at +4999 ms)
        assertNotNull(DeliveryTracker.pruneExpiredDelivered(nowElapsedMs = 14_999L))
        // Removed at 5 seconds (at +5000 ms)
        assertNull(DeliveryTracker.pruneExpiredDelivered(nowElapsedMs = 15_000L))
        assertEquals(0, DeliveryTracker.activeOrderCount())
    }

    @Test
    fun extra_hindiKeywordShoppingFilterMultiOrderSoonestEtaAndSuggested() {
        val settings = NovaSettings()

        // Hindi keyword "pahunch" -> step 4
        val hindiStatus = DeliveryTracker.parseDeliveryStatus("rider pahunchne wala hai")
        assertEquals(4, hindiStatus.step)
        assertFalse(hindiStatus.isDelivered)

        // General shopping app (Amazon): rejects offer, accepts out-for-delivery status
        val amazonOffer = DeliveryNotificationInput(
            sbnKey = "amz1",
            packageName = "in.amazon.mShop.android.shopping",
            appLabel = "Amazon",
            title = "Recommended for you",
            body = "Special offer on headphones today",
            isOngoing = true
        )
        assertEquals(DeliveryDecision.RejectPromo, DeliveryTracker.evaluateNotification(amazonOffer, settings))

        val amazonDelivery = DeliveryNotificationInput(
            sbnKey = "amz2",
            packageName = "in.amazon.mShop.android.shopping",
            appLabel = "Amazon",
            title = "Out for delivery",
            body = "Your package is out for delivery. Arriving in 1 hr",
            isOngoing = false
        )
        val amzAccepted = DeliveryTracker.evaluateNotification(amazonDelivery, settings) as DeliveryDecision.Accept
        assertEquals(3, amzAccepted.parsed.step)
        assertEquals("1 hr", amzAccepted.parsed.etaText)
        assertEquals(60, amzAccepted.parsed.etaMinutes)

        // Two active orders: soonest ETA wins (12 mins beats 1 hr), removing 12 mins falls back to 1 hr
        val zomato = DeliveryTracker.evaluateNotification(
            DeliveryNotificationInput(
                sbnKey = "zom1",
                packageName = "com.application.zomato",
                appLabel = "Zomato",
                title = "Order picked up",
                body = "Arriving in 12 mins",
                isOngoing = false
            ),
            settings
        ) as DeliveryDecision.Accept

        DeliveryTracker.upsertOrder(amzAccepted.parsed, null, null, nowElapsedMs = 1_000L)
        val (primary, _) = DeliveryTracker.upsertOrder(zomato.parsed, null, null, nowElapsedMs = 2_000L)
        assertEquals("zom1", primary?.sbnKey)
        assertEquals(2, DeliveryTracker.activeOrderCount())

        val afterRemoveSoonest = DeliveryTracker.removeOrder("zom1", nowElapsedMs = 3_000L)
        assertEquals("amz2", afterRemoveSoonest?.sbnKey)
        assertEquals(1, DeliveryTracker.activeOrderCount())

        // Unlisted app with delivery-like text -> Suggested, NOT auto-added
        val unlisted = DeliveryNotificationInput(
            sbnKey = "local1",
            packageName = "com.example.localtiffin",
            appLabel = "Local Tiffin",
            title = "Order confirmed",
            body = "Preparing your lunch, arriving in 20 mins",
            isOngoing = false
        )
        val suggest = DeliveryTracker.evaluateNotification(unlisted, settings)
        assertTrue(suggest is DeliveryDecision.Suggest)
        assertFalse(DeliveryTracker.isInDeliveryAppsList("com.example.localtiffin", "Local Tiffin", settings))

        // Word-boundary safety: "UPS" matches com.ups.mobile, NOT "Google Backups"
        assertTrue(DeliveryTracker.isKnownDeliveryApp("com.ups.mobile.android", "UPS Mobile"))
        assertFalse(DeliveryTracker.isKnownDeliveryApp("com.google.android.backups", "Backups"))
    }
}
