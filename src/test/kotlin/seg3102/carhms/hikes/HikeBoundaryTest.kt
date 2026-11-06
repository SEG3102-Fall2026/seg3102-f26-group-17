package seg3102.carhms.hikes

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*
import seg3102.carhms.domain.hikemanagement.*
import seg3102.carhms.domain.trail.entities.DifficultyLevel
import seg3102.carhms.domain.trail.valueobjects.OpenSeason
import java.time.Duration
import java.util.UUID

class HikeBoundaryTest {
    @Test fun `invalid create inputs leave no state or events`() {
        val cases: List<(HikeFixture) -> Unit> = listOf(
            { it.info = it.info.copy(capacity = 0) },
            { it.info = it.info.copy(description = " ") },
            { it.info = it.info.copy(expectedDuration = Duration.ZERO) },
            { it.info = it.info.copy(registrationDeadline = it.info.startDate.atTime(it.info.startTime)) },
            { it.info = it.info.copy(registrationDeadline = it.info.startDate.atTime(it.info.startTime).minusWeeks(2).minusSeconds(1)) },
            { it.trail!!.hikingPermitted = false },
            { it.trail!!.openSeason = OpenSeason("Summer", "June", "August") },
            { it.qualification = it.qualification!!.copy(level = 0) },
            { it.qualification = it.qualification!!.copy(issueDate = it.info.startDate.plusDays(1)) },
            { it.qualification = null }, { it.trail = null }, { it.signedIn = false },
            { it.info = it.info.copy(registrationDeadline = it.now) }
        )
        cases.forEachIndexed { index, change ->
            val f = HikeFixture(); change(f); f.invokeCreate()
            assertNotNull(f.error, "Case $index"); assertTrue(f.stored.isEmpty()); assertTrue(f.emitted.isEmpty())
        }
    }
    @Test fun `inclusive certificate expiry and winter season work`() {
        val f = HikeFixture()
        f.trail!!.openSeason = OpenSeason("Winter", "November", "March")
        f.qualification = f.qualification!!.copy(expiryDate = f.info.startDate, level = 1)
        f.invokeCreate(); assertNull(f.error)
        f.trail!!.difficulty = DifficultyLevel.DIFFICULT
        assertEquals("MODERATE", f.stored.getValue(f.createdId!!).difficulty)
        val first = f.createdId
        f.trail!!.difficulty = DifficultyLevel.MODERATE
        f.invokeCreate(); assertNull(f.error); assertNotEquals(first, f.createdId)
    }
    @Test fun `blank reason and duplicate cancellation do not mutate twice`() {
        val f = HikeFixture(); f.existing(); f.reason = " "
        f.invokeCancel(); assertNotNull(f.error); assertEquals(HikeStatus.FULL, f.hike.status); assertTrue(f.emitted.isEmpty())
        f.reason = "Storm"; f.error = null; f.invokeCancel(); assertNull(f.error)
        val count = f.emitted.size; f.invokeCancel(); assertNotNull(f.error)
        assertEquals(count, f.emitted.size); assertEquals(2, f.sent.size)
    }
    @Test fun `cancellation at start instant is rejected`() {
        val f = HikeFixture(); f.existing()
        assertThrows(IllegalArgumentException::class.java) { f.hike.cancel(f.actor, "Storm", f.hike.schedule.start) }
        assertEquals(HikeStatus.FULL, f.hike.status)
    }
    @Test fun `confirmed cancellation promotes first waiter and waitlist cancellation does not release capacity`() {
        val f = HikeFixture(); val h = f.existing()
        val extra = f.signupFactory.create(UUID.randomUUID(), f.now.plusMinutes(2), SignUpStatus.WAITLISTED)
        h.signUp(extra, f.now)
        val confirmed = h.signUps.first(); val waiter = h.signUps[1]
        h.cancelSignUp(extra.id, extra.hikerId, f.now)
        assertEquals(SignUpStatus.WAITLISTED, waiter.status); assertEquals(HikeStatus.FULL, h.status)
        val events = h.cancelSignUp(confirmed.id, confirmed.hikerId, f.now)
        assertEquals(SignUpStatus.CONFIRMED, waiter.status); assertEquals(0, h.remainingSpots)
        assertTrue(events.any { it.type == "SignUpConfirmed" && it.signUpId == waiter.id })
        h.cancelSignUp(waiter.id, waiter.hikerId, f.now)
        assertEquals(HikeStatus.OPEN, h.status); assertEquals(1, h.remainingSpots)
    }
    @Test fun `duplicate active signups and signup at deadline are rejected`() {
        val f = HikeFixture(); val h = f.existing()
        val duplicate = f.signupFactory.create(h.signUps.first().hikerId, f.now, SignUpStatus.WAITLISTED)
        assertThrows(IllegalArgumentException::class.java) { h.signUp(duplicate, f.now) }
        val other = f.signupFactory.create(UUID.randomUUID(), f.now, SignUpStatus.WAITLISTED)
        assertThrows(IllegalArgumentException::class.java) { h.signUp(other, h.schedule.registrationDeadline) }
        assertEquals(2, h.signUps.size)
    }
    @Test fun `closed registration cannot change and cancelled hike cannot reopen on deadline`() {
        val f = HikeFixture(); val h = f.existing(closed = true)
        assertThrows(IllegalArgumentException::class.java) { h.cancelSignUp(h.signUps[0].id, h.signUps[0].hikerId, f.now) }
        h.cancel(f.actor, "Storm", f.now)
        assertTrue(h.close(f.now).isEmpty()); assertEquals(HikeStatus.CANCELLED, h.status)
    }
}
