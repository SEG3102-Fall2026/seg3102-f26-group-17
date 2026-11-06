package seg3102.carhms.hikes

import seg3102.carhms.application.dtos.queries.HikeCreateDto
import seg3102.carhms.application.services.*
import seg3102.carhms.application.usecases.implementation.*
import seg3102.carhms.domain.hikemanagement.*
import seg3102.carhms.domain.trail.entities.*
import seg3102.carhms.domain.trail.valueobjects.*
import java.time.*
import java.util.UUID

/** In-memory test doubles only. Production adapters belong to the next deliverable. */
class HikeFixture {
    val clock: Clock = Clock.fixed(Instant.parse("2026-11-06T12:00:00Z"), ZoneOffset.UTC)
    val now: LocalDateTime = LocalDateTime.now(clock)
    val organizer: UUID = UUID.randomUUID()
    var actor: UUID = organizer
    var signedIn = true
    var administrator = false
    var qualification: OrganizerQualification? = OrganizerQualification(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), 3)
    var trail: Trail? = Trail(UUID.randomUUID(), "Pine", "Walking", "Gravel", DifficultyLevel.MODERATE,
        true, true, OpenSeason("All year", "January", "December"), TrailLocation("Gatineau", "Park"), TrailRoute(45.5, -75.9, "route"))
    var info = HikeCreateDto("Forest hike", "A guided hike", trail!!.id, LocalDate.of(2026, 11, 20), LocalTime.NOON,
        Duration.ofHours(2), LocalDateTime.of(2026, 11, 19, 12, 0), 1)
    val stored = linkedMapOf<UUID, Hike>()
    val emitted = mutableListOf<HikeEvent>()
    val sent = mutableListOf<CancellationNotice>()
    val pending = mutableListOf<CancellationNotice>()
    var emailAvailable = true
    val repository = object : HikeRepository {
        override fun findById(id: UUID) = stored[id]
        override fun save(hike: Hike) { stored[hike.id] = hike }
    }
    val factory = object : HikeFactory {
        override fun create(specification: HikeSpecification) = with(specification) {
            Hike(UUID.randomUUID(), creatorId, trailId, title, description, schedule, capacity, difficulty, meetingPoint)
        }
    }
    val signupFactory = object : SignUpFactory {
        override fun create(hikerId: UUID, joinedAt: LocalDateTime, status: SignUpStatus) = SignUp(UUID.randomUUID(), hikerId, joinedAt, status)
    }
    val emitter = object : HikeEventEmitter { override fun emit(event: HikeEvent) { emitted.add(event) } }
    val access = object : HikeAccessService {
        override fun requireSignedIn(userId: UUID) { check(signedIn && userId == actor) { "Access denied" } }
        override fun isAdministrator(userId: UUID) = administrator && userId == actor
        override fun organizerQualification(userId: UUID) = if (userId == organizer) qualification else null
    }
    val cache = object : CachedTrailService { override fun findById(id: UUID) = trail?.takeIf { it.id == id } }
    val emails = object : HikeEmailService {
        override fun sendCancellation(notice: CancellationNotice) { check(emailAvailable); sent.add(notice) }
    }
    val retries = object : FailedHikeNotificationStore { override fun retainForRetry(notice: CancellationNotice) { pending.add(notice) } }
    val facade = HikeFacade(factory, repository, emitter)
    val create = CreateHikeImpl(facade, access, cache, clock)
    val cancel = CancelHikeImpl(facade, access, emails, retries, clock)
    lateinit var hike: Hike
    var reason = "Unsafe weather"
    var error: Exception? = null
    var createdId: UUID? = null

    fun existing(started: Boolean = false, closed: Boolean = false): Hike {
        val start = if (started) now.minusHours(1) else now.plusDays(4)
        val deadline = if (started || closed) now.minusDays(1) else now.plusDays(3)
        hike = factory.create(HikeSpecification(organizer, trail!!.id, "Existing hike", "Test hike",
            HikeSchedule(start, Duration.ofHours(2), deadline), 1, "MODERATE", MeetingPoint(45.5, -75.9)))
        val joined = deadline.minusDays(1)
        hike.signUp(signupFactory.create(UUID.randomUUID(), joined, SignUpStatus.CONFIRMED), joined)
        hike.signUp(signupFactory.create(UUID.randomUUID(), joined.plusMinutes(1), SignUpStatus.WAITLISTED), joined.plusMinutes(1))
        if (closed) hike.close(now)
        repository.save(hike)
        return hike
    }
    fun invokeCreate() { try { createdId = create.createHike(actor, info) } catch (e: Exception) { error = e } }
    fun invokeCancel() { try { cancel.cancelHike(actor, hike.id, reason) } catch (e: Exception) { error = e } }
}
