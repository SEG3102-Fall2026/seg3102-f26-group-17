package seg3102.carhms.hikes

import io.cucumber.java.en.*
import org.junit.jupiter.api.Assertions.*
import seg3102.carhms.domain.hikemanagement.*
import java.util.UUID

class HikeSteps {
    private val f = HikeFixture()
    @Given("a signed-in approved hiking organizer") fun organizer() { assertNotNull(f.qualification) }
    @Given("complete hike information for an NCC trail where hiking is permitted") fun complete() { assertTrue(f.trail!!.hikingPermitted) }
    @Given("the hike date is within the trail's open season") fun season() { assertEquals("January", f.trail!!.openSeason.startMonth) }
    @Given("the registration deadline is no more than two weeks before the hike date") fun deadline() { assertTrue(f.info.registrationDeadline >= f.info.startDate.atTime(f.info.startTime).minusWeeks(2)) }
    @Given("the organizer's certification is valid on the hike date") fun certification() { assertTrue(f.qualification!!.expiryDate >= f.info.startDate) }
    @Given("the organizer's level is at least the trail's difficulty") fun level() { assertTrue(f.qualification!!.level >= f.trail!!.difficulty.ordinal) }
    @Given("the hike information is incomplete or violates the trail, season, or deadline requirements") fun invalid() { f.info = f.info.copy(title = "") }
    @Given("the organizer's certification expires before the hike date or their level is below the trail's difficulty") fun expired() { f.qualification = f.qualification!!.copy(expiryDate = f.info.startDate.minusDays(1)) }
    @Given("valid hike information") fun valid() { assertTrue(f.info.capacity > 0) }
    @Given("the NCC service is unavailable") fun nccUnavailable() { /* The use case has only a cache port; no live NCC dependency. */ }
    @Given("previously obtained NCC trail data is sufficient for validation") fun cache() { assertNotNull(f.cache.findById(f.info.trailId)) }
    @When("the application command createHike is invoked") fun create() { f.invokeCreate() }
    @Then("a new hike is created with a unique identifier") fun unique() { assertNull(f.error); assertNotNull(f.createdId); assertEquals(1, f.stored.size); assertEquals(f.createdId, f.emitted.single().hikeId); assertEquals("HikeCreated", f.emitted.single().type) }
    @Then("the hike is initialized from the hike information") fun initialized() {
        val h = f.stored.getValue(f.createdId!!)
        assertEquals(f.info.title, h.title); assertEquals(f.info.description, h.description)
        assertEquals(f.info.trailId, h.trailId); assertEquals(f.info.capacity, h.capacity)
        assertEquals(f.info.startDate.atTime(f.info.startTime), h.schedule.start)
        assertEquals(f.info.expectedDuration, h.schedule.duration); assertEquals(f.info.registrationDeadline, h.schedule.registrationDeadline)
    }
    @Then("the hike's difficulty and meeting point come from the trail") fun trailSnapshot() {
        val h = f.stored.getValue(f.createdId!!)
        assertEquals(f.trail!!.difficulty.name, h.difficulty)
        assertEquals(f.trail!!.trailRoute.startingLatitude, h.meetingPoint.latitude)
        assertEquals(f.trail!!.trailRoute.startingLongitude, h.meetingPoint.longitude)
    }
    @Then("the hike status is set to open") fun open() { assertNull(f.error); assertEquals(HikeStatus.OPEN, f.stored.getValue(f.createdId!!).status) }
    @Then("the organizer is recorded as the creator") fun creator() { assertEquals(f.organizer, f.stored.getValue(f.createdId!!).creatorId) }
    @Then("the system reports a validation error") fun validationError() { assertTrue(f.error is IllegalArgumentException) }
    @Then("no hike is created") fun noCreate() { assertTrue(f.stored.isEmpty()); assertTrue(f.emitted.isEmpty()) }
    @Then("the system rejects the request") fun rejected() { assertNotNull(f.error) }
    @Then("the hike is created using the previously obtained trail data") fun cachedCreated() { unique(); trailSnapshot() }
    @Given("a signed-in organizer of an existing hike") fun owningOrganizer() { f.existing() }
    @Given("the hike has not started and is not already cancelled") fun notStarted() { assertTrue(f.hike.schedule.start > f.now); assertNotEquals(HikeStatus.CANCELLED, f.hike.status) }
    @Given("a cancellation reason is provided") fun reason() { assertTrue(f.reason.isNotBlank()) }
    @Given("a signed-in administrator") fun admin() { f.actor = UUID.randomUUID(); f.administrator = true }
    @Given("an existing hike whose registration deadline has passed") fun deadlinePassed() { f.existing(closed = true) }
    @Given("the hike is closed and has not started") fun closed() { assertEquals(HikeStatus.CLOSED, f.hike.status); assertTrue(f.hike.schedule.start > f.now) }
    @Given("a signed-in user who is neither the hike's organizer nor an administrator") fun stranger() { f.actor = UUID.randomUUID() }
    @Given("an existing hike") fun existing() { f.existing() }
    @Given("an existing hike that has already started") fun started() { f.existing(started = true) }
    @Given("an existing hike that has not started and is not already cancelled") fun future() { f.existing() }
    @Given("email delivery is unavailable") fun noEmail() { f.emailAvailable = false }
    @When("the application command cancelHike is invoked") fun cancel() { f.invokeCancel() }
    @Then("the hike status is changed to cancelled") fun cancelled() { assertNull(f.error); assertEquals(HikeStatus.CANCELLED, f.hike.status); assertEquals(1, f.emitted.count { it.type == "HikeCancelled" }) }
    @Then("all confirmed and waitlisted sign-ups are changed to cancelled") fun signupsCancelled() { assertEquals(2, f.hike.signUps.size); assertTrue(f.hike.signUps.all { it.status == SignUpStatus.CANCELLED }); assertEquals(2, f.emitted.count { it.type == "SignUpCancelled" }) }
    @Then("the cancelling user and reason are recorded") fun recorded() { assertEquals(Cancellation(f.actor, f.reason, f.now), f.hike.cancellation) }
    @Then("affected hikers are notified by email with the reason") fun notified() { assertEquals(f.hike.signUps.map { it.hikerId }.toSet(), f.sent.map { it.hikerId }.toSet()); assertTrue(f.sent.all { it.reason == f.reason && it.hikeId == f.hike.id }) }
    @Then("access is denied") fun denied() { assertTrue(f.error is IllegalStateException) }
    @Then("the hike and its sign-ups remain unchanged") fun unchanged() { assertEquals(HikeStatus.FULL, f.hike.status); assertEquals(listOf(SignUpStatus.CONFIRMED, SignUpStatus.WAITLISTED), f.hike.signUps.map { it.status }); assertNull(f.hike.cancellation); assertTrue(f.emitted.isEmpty()); assertTrue(f.sent.isEmpty()) }
    @Then("the system rejects the cancellation") fun cancelRejected() { assertNotNull(f.error) }
    @Then("the hike and its confirmed and waitlisted sign-ups are cancelled") fun allCancelled() { cancelled(); signupsCancelled() }
    @Then("failed notifications are retained for retry") fun retries() { assertTrue(f.sent.isEmpty()); assertEquals(f.hike.signUps.map { it.hikerId }.toSet(), f.pending.map { it.hikerId }.toSet()); assertTrue(f.pending.all { it.reason == f.reason && it.hikeId == f.hike.id }) }
}
