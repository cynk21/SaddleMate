package com.example.saddlemate.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionGeoTest {

    @Test
    fun nearbyCells_returns9CellsIncludingCenter() {
        val center = RegionGeo.cellFor(52.009, 14.081)
        val cells = RegionGeo.nearbyCells(52.009, 14.081)
        assertEquals(9, cells.size)
        assertTrue(center in cells)
    }

    @Test
    fun isNearHome_distinguishesHomeStableFromAwayTrip() {
        val home = HomeStable("Heimat-Stall", 52.009, 14.081)
        val nearHome = GeoPoint(52.05, 14.12, 0L)
        val awayTrip = GeoPoint(53.55, 10.00, 0L) // Hamburg (~320 km away)
        assertTrue(RegionGeo.isNearHome(nearHome, home))
        assertFalse(RegionGeo.isNearHome(awayTrip, home))
    }
}
