package io.github.fowles.stochastic_strength.domain.location

import io.github.fowles.stochastic_strength.data.AppDatabase
import io.github.fowles.stochastic_strength.data.inMemoryAppDatabase
import io.github.fowles.stochastic_strength.data.model.KnownLocation
import io.github.fowles.stochastic_strength.platform.LocationProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationResolverTest {
    private val db: AppDatabase = inMemoryAppDatabase()
    @After fun tearDown() = db.close()

    private class FakeProvider(
        val coords: Pair<Double, Double>?,
        val name: String?,
        val hangFix: Boolean = false,
        val hangGeocode: Boolean = false,
    ) : LocationProvider {
        override suspend fun currentCoords() = if (hangFix) awaitCancellation() else coords
        override suspend fun reverseGeocode(lat: Double, lng: Double) = if (hangGeocode) awaitCancellation() else name
    }

    private fun resolver(p: LocationProvider) = LocationResolver(db, p) { _, _ -> }

    @Test
    fun fixWithin100m_matchesTheKnownLocation() = runTest {
        val id = db.knownLocationDao().insert(KnownLocation(name = "Gym", latitude = 40.0, longitude = -74.0))
        // ~55 m north
        val r = resolver(FakeProvider(40.0005 to -74.0, null)).resolve()
        assertEquals(LocationResolver.Resolved(id, "Gym", null), r)
    }

    @Test
    fun severalInRange_picksTheNearest() = runTest {
        db.knownLocationDao().insert(KnownLocation(name = "Far", latitude = 40.0008, longitude = -74.0))
        val near = db.knownLocationDao().insert(KnownLocation(name = "Near", latitude = 40.0001, longitude = -74.0))
        assertEquals(near, resolver(FakeProvider(40.0 to -74.0, null)).resolve().locationId)
    }

    @Test
    fun unknownFix_insertsAPlaceholderNamedRow_thenRenamesIt() = runTest {
        val r = resolver(FakeProvider(40.12345 to -74.98765, "12 Main St Springfield")).resolve()
        val pending = r.pendingGeocode!!
        assertEquals("40.1235, -74.9877", r.locationName)
        assertEquals("40.1235, -74.9877", db.knownLocationDao().getById(r.locationId!!)!!.name)
        assertEquals(LocationResolver.PendingGeocode(r.locationId!!, 40.12345, -74.98765, "40.1235, -74.9877"), pending)

        assertEquals("12 Main St Springfield", resolver(FakeProvider(null, "12 Main St Springfield")).nameFromGeocode(pending))
        assertEquals("12 Main St Springfield", db.knownLocationDao().getById(pending.locationId)!!.name)
    }

    @Test
    fun geocodeNullOrTimeout_keepsThePlaceholder() = runTest {
        val pending = resolver(FakeProvider(1.0 to 2.0, null)).resolve().pendingGeocode!!
        assertNull(resolver(FakeProvider(null, null)).nameFromGeocode(pending))
        assertNull(resolver(FakeProvider(null, "x", hangGeocode = true)).nameFromGeocode(pending))
        assertEquals("1.0000, 2.0000", db.knownLocationDao().getById(pending.locationId)!!.name)
    }

    @Test
    fun noFixOrHangingFix_isUnavailable() = runTest {
        val none = LocationResolver.Resolved(null, null, null)
        assertEquals(none, resolver(FakeProvider(null, null)).resolve())
        assertEquals(none, resolver(FakeProvider(1.0 to 2.0, null, hangFix = true)).resolve())
        assertEquals(emptyList<KnownLocation>(), db.knownLocationDao().getAll())
    }
}
