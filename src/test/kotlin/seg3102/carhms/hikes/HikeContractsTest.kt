package seg3102.carhms.hikes

import io.cucumber.core.cli.Main
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals

/** Run the two owned contracts through Cucumber from Gradle's JUnit Jupiter test task.
 * Explicit resources avoid claiming other members' unimplemented contracts pass.
 */
class HikeContractsTest {
    @Test fun createHikeContract() = runContract("create_hike")
    @Test fun cancelHikeContract() = runContract("cancel_hike")
    private fun runContract(name: String) {
        val result = Main.run(arrayOf("--glue", "seg3102.carhms.hikes", "--plugin", "pretty",
            "--plugin", "json:build/reports/cucumber/$name.json", "classpath:contracts/$name.feature"), javaClass.classLoader)
        assertEquals(0, result.toInt(), "Cucumber contract failed: $name")
    }
}
