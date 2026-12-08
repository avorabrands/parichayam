package com.parichayam.cafe

import com.parichayam.cafe.data.model.*
import com.parichayam.cafe.data.seed.SeedMenu
import com.parichayam.cafe.util.Geo
import com.parichayam.cafe.util.normalizeIndianMobile
import com.parichayam.cafe.util.rupees
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    @Test fun phoneNumbersAreNormalised() {
        assertEquals("9014498145", normalizeIndianMobile("9014498145"))
        assertEquals("9014498145", normalizeIndianMobile("+91 90144 98145"))
        assertEquals("9014498145", normalizeIndianMobile("09014498145"))
        assertNull(normalizeIndianMobile("12345"))
        assertNull(normalizeIndianMobile("5014498145")) // Indian mobiles start with 6-9
    }

    @Test fun rupeesUseIndianGrouping() {
        assertEquals("₹1,25,000", rupees(125000))
        assertEquals("₹249", rupees(249))
    }

    @Test fun distanceIsReasonable() {
        val d = Geo.distanceKm(RestaurantInfo.LAT, RestaurantInfo.LNG, RestaurantInfo.LAT + 0.018, RestaurantInfo.LNG)
        assertTrue("~2 km expected, got $d", d in 1.9..2.1)
        assertEquals(0.0, Geo.distanceKm(1.0, 1.0, 1.0, 1.0), 1e-9)
    }

    @Test fun statusFlowDependsOnOrderType() {
        assertEquals(OrderStatus.CONFIRMED, OrderStatus.next(OrderStatus.PLACED, OrderType.DELIVERY))
        assertEquals(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.next(OrderStatus.PREPARING, OrderType.DELIVERY))
        assertEquals(OrderStatus.READY, OrderStatus.next(OrderStatus.PREPARING, OrderType.TAKEAWAY))
        assertEquals(OrderStatus.COMPLETED, OrderStatus.next(OrderStatus.READY, OrderType.TAKEAWAY))
        assertNull(OrderStatus.next(OrderStatus.COMPLETED, OrderType.DELIVERY))
        assertNull(OrderStatus.next(OrderStatus.CANCELLED, OrderType.DELIVERY))
        assertNull("Unpaid online orders must not reach the kitchen", OrderStatus.next(OrderStatus.AWAITING_PAYMENT, OrderType.DELIVERY))
    }

    @Test fun seedMenuMatchesWebsite() {
        val items = SeedMenu.items
        assertEquals(31, items.size)
        assertEquals(items.size, items.map { it.id }.toSet().size)
        assertTrue(items.all { it.price > 0 })
        assertEquals(129, items.first { it.id == "chicken-dum-biryani" }.price)
    }

    @Test fun filtersSelectTheRightGroups() {
        val items = SeedMenu.items
        assertTrue(items.filter(MenuFilter.VEG::matches).all { it.veg })
        assertTrue(items.filter(MenuFilter.NON_VEG::matches).none { it.veg })
        assertEquals(items.size, items.count(MenuFilter.ALL::matches))
        MenuFilter.entries.filter { it != MenuFilter.ALL }.forEach { f -> assertTrue("$f has items", items.any(f::matches)) }
    }
}
