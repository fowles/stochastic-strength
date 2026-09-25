package io.github.fowles.stochastic_strength.domain.location

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AddressNameTest {
    @Test fun streetAddressWithNumberAndTown() =
        assertEquals("12 High St Springfield", addressName("12", "High St", "Springfield", "IL"))

    @Test fun streetWithoutNumber() =
        assertEquals("High St Springfield", addressName(null, "High St", "Springfield", "IL"))

    @Test fun noStreetFallsBackToTownAndRegion() =
        assertEquals("Springfield, IL", addressName("12", null, "Springfield", "IL"))

    @Test fun townOnly() = assertEquals("Springfield", addressName(null, null, "Springfield", null))

    @Test fun nothingUsable() = assertNull(addressName(null, null, null, "IL"))
}
