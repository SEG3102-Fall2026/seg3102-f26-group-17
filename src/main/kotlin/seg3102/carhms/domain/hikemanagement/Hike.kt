package seg3102.carhms.domain.hikemanagement

import java.time.Duration
import java.time.LocalDateTime
import java.util.UUID

enum class HikeStatus { OPEN, FULL, CLOSED, CANCELLED }
enum class SignUpStatus { CONFIRMED, WAITLISTED, CANCELLED }

data class HikeSchedule(val start: LocalDateTime, val duration: Duration, val registrationDeadline: LocalDateTime) {
    init {
        require(!duration.isZero && !duration.isNegative) { "Duration must be positive" }
        require(registrationDeadline < start && registrationDeadline >= start.minusWeeks(2)) {
            "Deadline must be before the start and at most two weeks earlier"
        }
    }
}

data class MeetingPoint(val latitude: Double, val longitude: Double) {
    init { require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid meeting point" } }
}

data class Cancellation(val userId: UUID, val reason: String, val cancelledAt: LocalDateTime) {
    init { require(reason.isNotBlank()) { "Cancellation requires a reason" } }
}

/** Child entity: changes are made only through its owning Hike. */
class SignUp(val id: UUID, val hikerId: UUID, val joinedAt: LocalDateTime, status: SignUpStatus) {
    var status: SignUpStatus = status
        private set
    internal fun cancel() { status = SignUpStatus.CANCELLED }
    internal fun confirm() { status = SignUpStatus.CONFIRMED }
}

data class HikeEvent(
    val hikeId: UUID,
    val type: String,
    val occurredAt: LocalDateTime,
    val actorId: UUID?,
    val signUpId: UUID? = null,
    val hikerId: UUID? = null
)

/** Aggregate root. Cross-aggregate associations are UUIDs; trail facts are creation-time snapshots. */
class Hike(
    val id: UUID,
    val creatorId: UUID,
    val trailId: UUID,
    val title: String,
    val description: String,
    val schedule: HikeSchedule,
    val capacity: Int,
    val difficulty: String,
    val meetingPoint: MeetingPoint
) {
    init {
        require(title.isNotBlank() && description.isNotBlank()) { "Title and description are required" }
        require(capacity > 0) { "Capacity must be positive" }
        require(difficulty in setOf("EASY", "MODERATE", "DIFFICULT", "MOST_DIFFICULT"))
    }
    var status = HikeStatus.OPEN
        private set
    var cancellation: Cancellation? = null
        private set
    private val registrations = mutableListOf<SignUp>()
    val signUps: List<SignUp> get() = registrations.toList()
    val remainingSpots: Int get() = capacity - registrations.count { it.status == SignUpStatus.CONFIRMED }

    fun signUp(signUp: SignUp, now: LocalDateTime): List<HikeEvent> {
        require(status in setOf(HikeStatus.OPEN, HikeStatus.FULL) && now < schedule.registrationDeadline)
        require(signUp.status != SignUpStatus.CANCELLED)
        require(registrations.none { it.id == signUp.id || (it.hikerId == signUp.hikerId && it.status != SignUpStatus.CANCELLED) })
        val expected = if (remainingSpots > 0) SignUpStatus.CONFIRMED else SignUpStatus.WAITLISTED
        require(signUp.status == expected) { "Sign-up status must reflect available capacity" }
        registrations.add(signUp)
        val events = mutableListOf(HikeEvent(id, "SignUpCreated", now, signUp.hikerId, signUp.id, signUp.hikerId))
        if (remainingSpots == 0 && status != HikeStatus.FULL) {
            status = HikeStatus.FULL
            events.add(HikeEvent(id, "HikeFilled", now, signUp.hikerId))
        }
        return events
    }

    fun cancelSignUp(signUpId: UUID, hikerId: UUID, now: LocalDateTime): List<HikeEvent> {
        require(status in setOf(HikeStatus.OPEN, HikeStatus.FULL) && now < schedule.registrationDeadline)
        val signup = registrations.single { it.id == signUpId && it.hikerId == hikerId }
        require(signup.status != SignUpStatus.CANCELLED)
        val releasedSpot = signup.status == SignUpStatus.CONFIRMED
        signup.cancel()
        val events = mutableListOf(HikeEvent(id, "SignUpCancelled", now, hikerId, signup.id, hikerId))
        if (releasedSpot) {
            // Stable sorting preserves insertion order for equal timestamps.
            registrations.filter { it.status == SignUpStatus.WAITLISTED }.minByOrNull { it.joinedAt }?.let {
                it.confirm()
                events.add(HikeEvent(id, "SignUpConfirmed", now, hikerId, it.id, it.hikerId))
            }
        }
        if (remainingSpots > 0 && status == HikeStatus.FULL) {
            status = HikeStatus.OPEN
            events.add(HikeEvent(id, "HikeReopened", now, hikerId))
        }
        return events
    }

    fun close(now: LocalDateTime): List<HikeEvent> {
        require(now >= schedule.registrationDeadline)
        if (status !in setOf(HikeStatus.OPEN, HikeStatus.FULL)) return emptyList()
        status = HikeStatus.CLOSED
        return listOf(HikeEvent(id, "HikeClosed", now, null))
    }

    fun cancel(userId: UUID, reason: String, now: LocalDateTime): List<HikeEvent> {
        require(now < schedule.start && status != HikeStatus.CANCELLED) { "Hike cannot be cancelled" }
        val details = Cancellation(userId, reason, now) // Validate before changing any state.
        val events = mutableListOf<HikeEvent>()
        registrations.filter { it.status != SignUpStatus.CANCELLED }.forEach {
            it.cancel()
            events.add(HikeEvent(id, "SignUpCancelled", now, userId, it.id, it.hikerId))
        }
        status = HikeStatus.CANCELLED
        cancellation = details
        events.add(HikeEvent(id, "HikeCancelled", now, userId))
        return events
    }
}
