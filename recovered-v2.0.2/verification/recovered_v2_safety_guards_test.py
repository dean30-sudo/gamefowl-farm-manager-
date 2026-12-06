from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
KOTLIN = ROOT / "app/src/main/kotlin/com/dean/gamefowlmanager"
SESSION_FILES = (
    KOTLIN / "MainActivity.kt",
    KOTLIN / "feature/birds/BirdsScreen.kt",
    KOTLIN / "feature/breeding/BreedingScreen.kt",
    KOTLIN / "feature/hatch/HatchScreen.kt",
    KOTLIN / "feature/health/HealthScreen.kt",
    KOTLIN / "feature/home/HomeViewModel.kt",
    KOTLIN / "feature/inventory/InventoryScreen.kt",
    KOTLIN / "feature/more/MoreScreen.kt",
    KOTLIN / "feature/reports/ReportsScreen.kt",
)


class RecoveredV2SafetyGuards(unittest.TestCase):
    def test_no_inactive_staff_fallback_remains(self):
        for path in SESSION_FILES[:-1]:
            with self.subTest(path=str(path.relative_to(ROOT))):
                source = path.read_text(encoding="utf-8")
                self.assertNotIn("staff.firstOrNull()", source)
                self.assertNotIn("members.firstOrNull()", source)

    def test_inventory_requires_explicit_active_session_operator(self):
        source = SESSION_FILES[6].read_text(encoding="utf-8")
        self.assertIn(
            "staff.find { it.personId == personId && it.isActive == 1 }?.personId",
            source,
        )
        self.assertNotIn(
            "?: staff.firstOrNull { it.isActive == 1 }?.personId",
            source,
        )

    def test_feature_sessions_never_fall_back_to_another_operator(self):
        for path in SESSION_FILES[:-1]:
            with self.subTest(path=str(path.relative_to(ROOT))):
                source = path.read_text(encoding="utf-8")
                self.assertNotIn("?: staff.firstOrNull { it.isActive == 1 }?.personId", source)
                self.assertNotIn("?: staff.firstOrNull { it.role == FarmRole.FARM_OWNER.name", source)
                self.assertNotIn("members.firstOrNull { it.role == FarmRole.FARM_OWNER.name", source)
        session_manager = (KOTLIN / "data/local/FarmSessionManager.kt").read_text(encoding="utf-8")
        self.assertIn("fun setSession(farmId: String, personId: String?)", session_manager)
        self.assertIn("if (personId == null) remove(KEY_PERSON_ID)", session_manager)

    def test_hatch_egg_assignment_requires_active_cycle(self):
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        start = repository.index("suspend fun assignEggLot(")
        end = repository.index("\n    suspend fun recordAggregateOutcome(", start)
        method = repository[start:end]
        self.assertIn('cycle.status == "ACTIVE"', method)
        self.assertIn("Egg lots can only be assigned to an ACTIVE incubation cycle.", method)
        self.assertNotIn("require(hatchDao.getCycle(farmId, cycleId) != null)", method)

    def test_aggregate_hatch_outcomes_reject_aborted_cycles_and_are_audited(self):
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        start = repository.index("suspend fun recordAggregateOutcome(")
        end = repository.index("\n    fun observeCohorts(", start)
        method = repository[start:end]
        self.assertIn('cycle.status != "ABORTED"', method)
        self.assertIn("any { it > 0 }", method)
        self.assertIn("Hatch outcome note is too long", method)
        self.assertIn("sumOf { it.toLong() }", method)
        self.assertIn("alreadyRecorded + total <= assignment.quantitySet.toLong()", method)
        self.assertIn('action = "RECORD_AGGREGATE_HATCH_OUTCOME"', method)
        self.assertIn('entityType = "INCUBATION_ASSIGNMENT"', method)

    def test_feeding_observation_does_not_deduct_stock_and_explicit_issue_uses_v3_ledger(self):
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        observation_start = repository.index("fun recordFeeding(")
        observation_end = repository.index("\n    }", observation_start)
        observation = repository[observation_start:observation_end]
        self.assertIn("insertFeedingRecord(", observation)
        self.assertNotIn("recordMovement(", observation)
        self.assertNotIn("issueFeedConsumption(", observation)

        issue_start = repository.index("suspend fun issueFeedConsumption(")
        issue_end = repository.index("\n    suspend fun reverseMovement(", issue_start)
        issue = repository[issue_start:issue_end]
        self.assertIn('categoryCode.equals("FEED"', issue)
        self.assertIn('movementType = "STOCK_ISSUE"', issue)
        self.assertIn('sourceType = "FEEDING"', issue)
        self.assertIn("idempotencyKey", issue)
        self.assertIn("FEED_CONSUMPTION_ISSUED", issue)
        self.assertIn("dao.getByIdempotencyKey(farmId, key)?.let { prior ->", issue)
        self.assertIn("prior.quantityDeltaBaseUnits == -baseUnits", issue)
        self.assertIn('prior.sourceType == "FEEDING"', issue)
        self.assertIn("return@withTransaction prior", issue)
        self.assertLess(
            issue.index("dao.getByIdempotencyKey(farmId, key)"),
            issue.index("occurredAtUtc = Instant.now().toString()"),
        )

        inventory_ui = (KOTLIN / "feature/inventory/InventoryScreen.kt").read_text(encoding="utf-8")
        self.assertIn("R.string.feed_stock_issue_title", inventory_ui)
        self.assertIn("R.string.feed_issue_confirm", inventory_ui)
        self.assertIn("issueFeedConsumption(", inventory_ui)

    def test_hatch_mortality_is_assignment_scoped_append_only_and_capacity_guarded(self):
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        start = repository.index("suspend fun recordChickMortality(")
        end = repository.index("\n    fun observeHatchChickEvents(", start)
        method = repository[start:end]
        self.assertIn("require(count > 0)", method)
        self.assertIn("getAssignmentAvailableChicks(farmId, assignmentId)", method)
        self.assertIn("getHatchChickEventByIdempotencyKey", method)
        self.assertIn("prior.payloadHash == payloadHash", method)
        self.assertIn('eventType = "MORTALITY"', method)
        self.assertIn("deltaCount = -count", method)
        self.assertIn("coreDao.insertAuditLog(", method)
        migration = (KOTLIN / "data/local/migration/GfmMigrations.kt").read_text(encoding="utf-8")
        self.assertIn("Post-hatch event exceeds available hatched chicks", migration)
        self.assertIn("hatch_chick_events is append-only", migration)

    def test_reports_do_not_switch_to_an_arbitrary_farm(self):
        source = SESSION_FILES[-1].read_text(encoding="utf-8")
        self.assertNotIn(
            "farms.find { it.farmId == session.farmId } ?: farms.firstOrNull()",
            source,
        )

    def test_all_repository_writes_require_the_selected_session_actor(self):
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        gate_start = repository.index("internal suspend fun requireActiveOperator(")
        gate_end = repository.index("\n    internal suspend fun runIdempotent(", gate_start)
        gate = repository[gate_start:gate_end]
        self.assertIn("val activeSession = sessionManager.session.value", gate)
        self.assertIn("activeSession.farmId == farmId && activeSession.personId == personId", gate)
        self.assertIn("must be performed by the explicitly selected active farm operator", gate)

    def test_c10_reversal_is_fail_closed_at_all_layers(self):
        policy = (KOTLIN / "domain/policy/GfmPolicies.kt").read_text(encoding="utf-8")
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        database = (KOTLIN / "data/local/GfmDatabase.kt").read_text(encoding="utf-8")
        sql = (ROOT / "app/src/main/assets/gfm_schema_v2.sql").read_text(encoding="utf-8")
        v3_overlay = (ROOT / "app/src/main/assets/gfm_schema_v3_migration_2_3.sql").read_text(encoding="utf-8")
        inventory = (KOTLIN / "feature/inventory/InventoryScreen.kt").read_text(encoding="utf-8")

        self.assertIn("C10PhysicalVerificationUnavailable", policy)
        self.assertIn("throw PolicyViolation.C10PhysicalVerificationUnavailable()", repository)
        entities = (KOTLIN / "data/local/GfmEntities.kt").read_text(encoding="utf-8")
        daos = (KOTLIN / "data/local/GfmDaos.kt").read_text(encoding="utf-8")
        migration = (KOTLIN / "data/local/migration/GfmMigrations.kt").read_text(encoding="utf-8")
        self.assertIn("object V3StockSchemaContract", database)
        self.assertGreaterEqual(database.count("V3StockSchemaContract.install(db)"), 2)
        self.assertIn("V3InventoryItemEntity::class", database)
        self.assertIn("V3InventoryLotEntity::class", database)
        self.assertIn("V3StockMovementEntity::class", database)
        self.assertIn("V3InventoryItemEntity", entities)
        self.assertIn("V3InventoryLotEntity", entities)
        self.assertIn("V3StockMovementEntity", entities)
        self.assertIn("interface V3StockDao", daos)
        self.assertIn("abstract fun v3StockDao()", database)
        self.assertIn("import com.dean.gamefowlmanager.data.local.V3StockSchemaContract", migration)
        self.assertIn("V3StockSchemaContract.install(db)", migration)
        self.assertIn("trg_c10_v3_reversal_fail_closed", database)
        self.assertIn("trg_c10_v3_inbound_fail_closed", database)
        self.assertIn("trg_c10_reversal_inbound_disabled", sql)
        self.assertIn("trg_c10_v3_reversal_fail_closed", v3_overlay)
        self.assertIn("trg_c10_v3_inbound_fail_closed", v3_overlay)
        self.assertIn("R.string.legacy_stock_reversal_disabled_title", inventory)  # legacy REAL reversal path remains disabled
        self.assertIn("suspend fun reverseMovement(command: V3StockReversalCommand)", repository)
        self.assertNotIn('?: approvers.firstOrNull()', inventory)
        self.assertNotIn('?: approvers.first()', inventory)
        self.assertNotIn('?: verifiers.first()', inventory)
        self.assertIn("V3StockReversalCaseEntity::class", database)
        self.assertIn("MIGRATION_3_4", migration)
        self.assertIn("trg_v3_stock_reversal_cases_validate", database)
        self.assertIn("trg_v3_stock_reversal_cases_security_gate", database)
        self.assertIn("R.string.stock_reversal_history_title", inventory)
        self.assertIn("throw PolicyViolation.C10PhysicalVerificationUnavailable()", repository)
        self.assertIn("C10_REVERSAL_INBOUND", database)



    def test_integer_ledger_c10_reversal_is_blocked_until_security_approval(self):
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        database = (KOTLIN / "data/local/GfmDatabase.kt").read_text(encoding="utf-8")
        entities = (KOTLIN / "data/local/GfmEntities.kt").read_text(encoding="utf-8")
        inventory = (KOTLIN / "feature/inventory/InventoryScreen.kt").read_text(encoding="utf-8")

        self.assertIn("throw PolicyViolation.C10PhysicalVerificationUnavailable()", repository)
        self.assertIn("internal suspend fun requireActiveMembership(", repository)
        self.assertIn("NEW.evidence_reference NOT LIKE 'content://%'", database)
        self.assertIn("trg_v3_stock_reversal_cases_security_gate", database)
        self.assertIn("a.mime_type=NEW.evidence_mime_type", database)
        self.assertIn("c.movement_payload_hash=NEW.payload_hash", database)
        self.assertIn("stock_reversal_security_gate_message", inventory)
        self.assertNotIn("reverseV3Movement(", inventory)
        self.assertNotIn("c10EvidencePicker.launch", inventory)
        self.assertIn("trg_v3_c10_evidence_attachments_append_only_delete", database)
        self.assertIn("evidence_mime_type", entities)
        self.assertIn("Open evidence", inventory)

    def test_new_inventory_writes_use_scaled_integer_ledger(self):
        inventory = (KOTLIN / "feature/inventory/InventoryScreen.kt").read_text(encoding="utf-8")
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        daos = (KOTLIN / "data/local/GfmDaos.kt").read_text(encoding="utf-8")

        self.assertIn("V3StockRepository", inventory)
        self.assertIn("v3StockRepository.observeItems", inventory)
        self.assertIn("v3StockRepository.observeLots", inventory)
        self.assertIn("v3StockRepository.observeMovements", inventory)
        self.assertIn("viewModel.createV3Item", inventory)
        self.assertIn("viewModel.createV3Lot", inventory)
        self.assertIn("viewModel.recordV3Movement", inventory)
        self.assertIn("Integer Ledger v3", inventory)
        self.assertIn("BigDecimal(quantity.trim())", inventory)
        self.assertIn("V3StockUnits.toBaseUnits", repository)
        self.assertIn("quantity_delta_base_units", daos)
        self.assertIn("Legacy REAL stock writes are read-only", inventory)
        self.assertNotIn(r"\${", inventory)
        self.assertNotIn("inventoryRepository.receiveLotAndStock", inventory)
        self.assertNotIn("inventoryRepository.recordStockMovement", inventory)

    def test_aggregate_hatch_flow_is_wired_without_per_egg_crud(self):
        hatch_ui = (KOTLIN / "feature/hatch/HatchScreen.kt").read_text(encoding="utf-8")
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        daos = (KOTLIN / "data/local/GfmDaos.kt").read_text(encoding="utf-8")

        self.assertIn("viewModel.assignEggLot", hatch_ui)
        self.assertIn("viewModel.recordAggregateOutcome", hatch_ui)
        self.assertIn("fun assignEggLot", hatch_ui)
        self.assertIn("fun recordAggregateOutcome", hatch_ui)
        self.assertIn("suspend fun assignEggLot", repository)
        self.assertIn("suspend fun recordAggregateOutcome", repository)
        self.assertIn("assignedQuantityForLot", repository)
        self.assertIn("cumulativeOutcomeQuantity", repository)
        self.assertIn("fun observeAssignments", daos)
        self.assertIn("fun observeOutcomes", daos)
        entities = (KOTLIN / "data/local/GfmEntities.kt").read_text(encoding="utf-8")
        self.assertIn("bird_hatch_source_links", entities)
        self.assertIn("hatch_chick_events", entities)
        self.assertIn("identifyChickAsBird", repository)
        self.assertIn("recordChickMortality", repository)
        self.assertIn("Identify Chick → Bird", hatch_ui)
        self.assertNotIn("Legacy cohort initialization (separate workflow)", hatch_ui)
        self.assertNotIn("Record Legacy Hatch & Create Cohort", hatch_ui)
        self.assertNotIn("state.batches", hatch_ui)
        self.assertNotIn("PerEggEntity", hatch_ui + repository + daos)

    def test_hatch_v5_migration_uses_assignment_source_and_preserves_legacy_rows(self):
        entities = (KOTLIN / "data/local/GfmEntities.kt").read_text(encoding="utf-8")
        database = (KOTLIN / "data/local/GfmDatabase.kt").read_text(encoding="utf-8")
        migration = (KOTLIN / "data/local/migration/GfmMigrations.kt").read_text(encoding="utf-8")
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        birds_ui = (KOTLIN / "feature/birds/BirdsScreen.kt").read_text(encoding="utf-8")
        self.assertIn('tableName = "bird_hatch_source_links"', entities)
        self.assertIn('tableName = "hatch_chick_events"', entities)
        self.assertIn("version = 5", database)
        self.assertIn("GfmMigrations.MIGRATION_4_5", database)
        self.assertIn("val MIGRATION_4_5", migration)
        self.assertIn("REFERENCES incubation_assignments", migration)
        self.assertIn("Legacy hatch ledger is read-only", migration)
        self.assertIn("ALTER TABLE health_subjects ADD COLUMN assignment_id", migration)
        self.assertIn("is append-only", migration)
        self.assertIn("prior.payloadHash == payloadHash", repository)
        self.assertIn("idempotency_key", entities)
        self.assertIn("getAssignmentAvailableChicks", repository)
        self.assertIn("Legacy hatch_batch creation is disabled", repository)
        self.assertIn("observeBirdHatchSourceLinks(farmId)", birds_ui)
        self.assertIn("Hatch Source Assignment", birds_ui)
        self.assertIn("CREATE TABLE IF NOT EXISTS hatch_chick_events", migration)
        self.assertIn("CREATE TABLE IF NOT EXISTS bird_hatch_source_links", migration)
        self.assertIn("trg_hatch_chick_events_insert_guard", migration)
        self.assertIn("trg_bird_hatch_source_links_insert_guard", migration)
        self.assertIn("trg_hatch_chick_events_append_only_update", migration)
        self.assertIn("trg_bird_hatch_source_links_append_only_delete", migration)
        database_provider = database.split("fun provideGfmDatabase", 1)[1]
        on_create = database_provider.split("override fun onCreate(db: SupportSQLiteDatabase)", 1)[1].split("}", 1)[0]
        self.assertIn("HatchSchemaContract.install(db)", on_create)
        hatch_ui = (KOTLIN / "feature/hatch/HatchScreen.kt").read_text(encoding="utf-8")
        self.assertIn("recordChickMortality", hatch_ui)
        self.assertIn("identifyChickAsBird", repository)
        self.assertNotIn("observeCohortCounts(farmId)", hatch_ui)
        self.assertNotIn("observeHatchBatches(farmId)", hatch_ui)

    def test_health_and_vaccination_support_assignment_scoped_chicks(self):
        entities = (KOTLIN / "data/local/GfmEntities.kt").read_text(encoding="utf-8")
        daos = (KOTLIN / "data/local/GfmDaos.kt").read_text(encoding="utf-8")
        repository = (KOTLIN / "data/repository/GfmRepositories.kt").read_text(encoding="utf-8")
        health_ui = (KOTLIN / "feature/health/HealthScreen.kt").read_text(encoding="utf-8")
        migration = (KOTLIN / "data/local/migration/GfmMigrations.kt").read_text(encoding="utf-8")
        database = (KOTLIN / "data/local/GfmDatabase.kt").read_text(encoding="utf-8")
        self.assertIn('ColumnInfo(name = "assignment_id") val assignmentId', entities)
        self.assertIn("getHealthSubjectByAssignment", daos)
        self.assertIn('"HATCH_ASSIGNMENT"', repository)
        self.assertIn("getAssignmentAvailableChicks(farmId, assignmentId)", repository)
        self.assertIn('"HATCH_ASSIGNMENT"', health_ui)
        self.assertIn("eligibleChickAssignments", health_ui)
        self.assertNotIn("state.cohorts", health_ui)
        self.assertIn("ALTER TABLE health_subjects ADD COLUMN assignment_id", migration)
        self.assertIn("trg_health_subjects_assignment_availability", database)

    def test_home_and_reports_use_canonical_assignment_hatch_metrics(self):
        home = (KOTLIN / "feature/home/HomeViewModel.kt").read_text(encoding="utf-8")
        home_ui = (KOTLIN / "feature/home/HomeScreen.kt").read_text(encoding="utf-8")
        reports = (KOTLIN / "feature/reports/ReportsScreen.kt").read_text(encoding="utf-8")
        for source in (home, reports):
            self.assertIn("observeAssignments(farmId)", source)
            self.assertIn("observeOutcomes(farmId)", source)
            self.assertIn("observeHatchChickEvents(farmId)", source)
            self.assertNotIn("observeHatchBatches(farmId)", source)
            self.assertNotIn("observeCohortCounts(farmId)", source)
        self.assertIn("unidentifiedChickCount", home)
        self.assertIn("Unidentified Chicks", home_ui)
        self.assertIn("activeUnidentifiedChicks", reports)
        self.assertIn("unidentifiedChicks", reports)

    def test_feeding_copy_matches_observation_only_behavior_and_localizes(self):
        inventory = (KOTLIN / "feature/inventory/InventoryScreen.kt").read_text(encoding="utf-8")
        english = (ROOT / "app/src/main/res/values/strings.xml").read_text(encoding="utf-8")
        burmese = (ROOT / "app/src/main/res/values-my/strings.xml").read_text(encoding="utf-8")
        self.assertIn("R.string.feeding_observation_title", inventory)
        self.assertIn("R.string.feeding_observation_record", inventory)
        self.assertNotIn("Record Feeding & Deduct", inventory)
        self.assertNotIn("Deduct Stock", inventory)
        feeding_keys = (
            "feeding_observation_only_title", "feeding_observation_only_message",
            "feed_formulation_create_title", "feed_formulation_name_hint",
            "feed_formulation_ingredients_hint", "feed_stage_chick", "feed_stage_grower",
            "feed_stage_breeder", "feed_stage_conditioning", "feed_formulation_save",
            "feed_formulation_saved_format", "feeding_observation_title",
            "feeding_observation_prerequisite", "feeding_formulation_label",
            "feeding_source_lot_label", "feeding_quantity_fed_label",
            "feeding_observation_record", "feeding_observation_saved",
            "feed_stock_issue_title", "feed_stock_issue_separate_title",
            "feed_stock_issue_separate_message", "feed_item_create_prerequisite",
            "feed_item_label", "feed_lot_create_prerequisite", "feed_lot_label",
            "feed_available_format", "feed_actual_quantity_issued_format",
            "feed_reference_label", "feed_issue_quantity_positive_error",
            "feed_issue_reference_required_error", "feed_issue_confirm",
            "feed_issue_posted", "feeding_history_count_format",
            "feeding_history_quantity_format", "feeding_history_lot_format",
        )
        for key in feeding_keys:
            with self.subTest(key=key):
                self.assertIn(f'name="{key}"', english)
                self.assertIn(f'name="{key}"', burmese)



    def test_feeding_and_settings_have_separate_reachable_routes(self):
        navigation = (KOTLIN / "ui/navigation/AppNavGraph.kt").read_text(encoding="utf-8")
        destinations = (KOTLIN / "ui/navigation/AppDestination.kt").read_text(encoding="utf-8")
        home = (KOTLIN / "feature/home/HomeScreen.kt").read_text(encoding="utf-8")
        more = (KOTLIN / "feature/more/MoreScreen.kt").read_text(encoding="utf-8")
        settings = (KOTLIN / "feature/more/SettingsScreen.kt").read_text(encoding="utf-8")
        inventory = (KOTLIN / "feature/inventory/InventoryScreen.kt").read_text(encoding="utf-8")

        self.assertIn('const val FEEDING = "more/feeding"', destinations)
        self.assertIn('const val SETTINGS = "more/settings"', destinations)
        self.assertIn("onNavigateFeeding", home)
        self.assertIn("QuickActionButton(stringResource(R.string.module_feeding)", home)
        self.assertIn("onNavigateFeeding = { navController.navigate(MoreSubRoute.FEEDING) }", navigation)
        self.assertIn("initialTab = 2", navigation)
        self.assertIn("remember(initialTab)", inventory)
        self.assertIn("onOpenSettings", more)
        self.assertIn("MoreSubRoute.SETTINGS", navigation)
        self.assertIn("SettingsScreen(themeMode, onThemeModeChange)", navigation)
        self.assertIn("fun SettingsScreen(", settings)

    def test_burmese_and_english_app_locales_are_wired(self):
        manifest = (ROOT / "app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
        locale_config = (ROOT / "app/src/main/res/xml/locales_config.xml").read_text(encoding="utf-8")
        english = (ROOT / "app/src/main/res/values/strings.xml").read_text(encoding="utf-8")
        burmese = (ROOT / "app/src/main/res/values-my/strings.xml").read_text(encoding="utf-8")
        activity = (KOTLIN / "MainActivity.kt").read_text(encoding="utf-8")
        destinations = (KOTLIN / "ui/navigation/AppDestination.kt").read_text(encoding="utf-8")
        navigation = (KOTLIN / "ui/navigation/AppNavGraph.kt").read_text(encoding="utf-8")
        settings = (KOTLIN / "feature/more/SettingsScreen.kt").read_text(encoding="utf-8")
        gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('android:localeConfig="@xml/locales_config"', manifest)
        self.assertIn('android:name="my"', locale_config)
        self.assertIn('android:name="en"', locale_config)
        self.assertIn('name="nav_home"', english)
        self.assertIn('name="nav_home"', burmese)
        self.assertIn('name="backup_restore_gate"', english)
        self.assertIn('name="backup_restore_gate"', burmese)
        self.assertIn("AppCompatActivity", activity)
        self.assertIn("labelRes", destinations)
        self.assertIn("stringResource(dest.labelRes)", navigation)
        self.assertIn("setApplicationLocales", settings)
        self.assertIn("androidx.appcompat:appcompat", gradle)

if __name__ == "__main__":
    unittest.main(verbosity=2)
