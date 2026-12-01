from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SESSION_FILES = (
    "app/src/main/kotlin/com/dean/gamefowlmanager/MainActivity.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/birds/BirdsScreen.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/breeding/BreedingScreen.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/hatch/HatchScreen.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/health/HealthScreen.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/home/HomeViewModel.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/inventory/InventoryScreen.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/more/MoreScreen.kt",
    "app/src/main/kotlin/com/dean/gamefowlmanager/feature/reports/ReportsScreen.kt",
)


class SessionContextStaticGuards(unittest.TestCase):
    def test_no_unfiltered_staff_or_member_fallback(self):
        for relative_path in SESSION_FILES:
            with self.subTest(path=relative_path):
                source = (ROOT / relative_path).read_text(encoding="utf-8")
                self.assertNotIn("staff.firstOrNull()", source)
                self.assertNotIn("members.firstOrNull()", source)

    def test_reports_never_falls_back_to_an_arbitrary_farm(self):
        source = (ROOT / SESSION_FILES[-1]).read_text(encoding="utf-8")
        self.assertNotIn(
            "farms.find { it.farmId == session.farmId } ?: farms.firstOrNull()",
            source,
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
