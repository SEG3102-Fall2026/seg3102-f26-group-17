package seg3102.carhms.domain.hikemanagement

import java.time.LocalDateTime
import java.util.UUID

data class HikeSpecification(
    val creatorId: UUID, val trailId: UUID, val title: String, val description: String,
    val schedule: HikeSchedule, val capacity: Int, val difficulty: String, val meetingPoint: MeetingPoint
)

interface HikeFactory { fun create(specification: HikeSpecification): Hike }
interface SignUpFactory { fun create(hikerId: UUID, joinedAt: LocalDateTime, status: SignUpStatus): SignUp }
interface HikeRepository {
    fun findById(id: UUID): Hike?
    fun save(hike: Hike)
}
interface HikeEventEmitter { fun emit(event: HikeEvent) }

class HikeFacade(private val factory: HikeFactory, private val repository: HikeRepository, private val events: HikeEventEmitter) {
    fun create(specification: HikeSpecification, now: LocalDateTime): UUID {
        require(specification.schedule.start > now) { "Hike must start in the future" }
        require(specification.schedule.registrationDeadline > now) { "Registration deadline must be in the future" }
        val hike = factory.create(specification)
        repository.save(hike)
        events.emit(HikeEvent(hike.id, "HikeCreated", now, hike.creatorId))
        return hike.id
    }

    fun findById(id: UUID): Hike = repository.findById(id) ?: throw IllegalArgumentException("Unknown hike")

    fun cancel(id: UUID, userId: UUID, isAdministrator: Boolean, reason: String, now: LocalDateTime): List<UUID> {
        val hike = findById(id)
        check(isAdministrator || hike.creatorId == userId) { "Access denied" }
        val affected = hike.signUps.filter { it.status != SignUpStatus.CANCELLED }.map { it.hikerId }.distinct()
        val changes = hike.cancel(userId, reason, now)
        repository.save(hike)
        changes.forEach(events::emit)
        return affected
    }
}
