package com.tongtongstudio.ami.domain.usecase

import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.tongtongstudio.ami.data.dao.AssessmentDao
import com.tongtongstudio.ami.data.dao.CategoryDao
import com.tongtongstudio.ami.data.dao.RecurrenceInfoDao
import com.tongtongstudio.ami.data.dao.ReminderDao
import com.tongtongstudio.ami.data.dao.TaskCompletionDao
import com.tongtongstudio.ami.data.dao.TaskDao
import com.tongtongstudio.ami.data.dao.WorkSessionDao
import jakarta.inject.Inject
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

class ImportDatabaseUseCase @Inject constructor(
    private val taskDao: TaskDao,
    private val categoryDao: CategoryDao,
    private val reminderDao: ReminderDao,
    private val workSessionDao: WorkSessionDao,
    private val assessmentDao: AssessmentDao,
    private val recurrenceInfoDao: RecurrenceInfoDao,
    private val taskCompletionDao: TaskCompletionDao,
) {

    companion object {
        private const val TAG = "ImportDatabaseUseCase"
    }

    suspend operator fun invoke(json: String): Result<Unit> {
        val result = runCatching {
            Log.i(TAG, "Starting database import from JSON. Length: ${json.length}")

            val dto = try {
                Gson().fromJson(json, DatabaseBackupDto::class.java)
            } catch (e: JsonSyntaxException) {
                Log.e(TAG, "JSON Syntax Exception while parsing backup file", e)
                throw ImportException.InvalidFormat
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error while parsing JSON backup file", e)
                throw e
            }

            if (dto == null) {
                Log.e(TAG, "Parsed DatabaseBackupDto is null")
                throw ImportException.InvalidFormat
            }

            Log.i(
                TAG, "Parsed DTO successfully: " +
                        "categories=${dto.categories.size}, " +
                        "recurrence infos=${dto.recurrenceInfos.size}, " +
                        "tasks=${dto.tasks.size}, " +
                        "tasks completions=${dto.taskCompletions.size}, " +
                        "workSessions=${dto.workSessions.size}, " +
                        "reminders=${dto.reminders.size}, " +
                        "assessments=${dto.assessments.size}"
            )

            try {
                Log.i(TAG, "Inserting categories (${dto.categories.size})...")
                categoryDao.insertCategories(dto.categories)

                Log.i(TAG, "Inserting task recurrence infos (${dto.recurrenceInfos.size})...")
                recurrenceInfoDao.insertRecurrenceInfos(dto.recurrenceInfos)

                Log.i(TAG, "Inserting tasks (${dto.tasks.size})...")
                /*for (task in dto.tasks.filter { dto.recurrenceInfos.map { it.recurrenceId }.contains(it.recurrenceInfosId) || it.recurrenceInfosId == null }.sortedWith(compareBy({it.dependencyId}, {it.parentTaskId},{ it.id }))) {
                    Log.i(TAG,task.toString())
                    taskDao.insert(task)
                }*/
                taskDao.insertTasks(dto.tasks.filter { dto.recurrenceInfos.map { it.recurrenceId }.contains(it.recurrenceInfosId) || it.recurrenceInfosId == null }.sortedWith(compareBy({it.dependencyId}, {it.parentTaskId},{ it.id })))

                Log.i(TAG, "Inserting task completions (${dto.taskCompletions.size})...")
                taskCompletionDao.insert(dto.taskCompletions)

                val listInsertedTasks = taskDao.getAllTasks().first()

                Log.i(TAG, "Inserting work sessions (${dto.workSessions.size})...")
                workSessionDao.insertWorkSessions(dto.workSessions.filter { workSession -> listInsertedTasks.map { it.id }.contains(workSession.parentTaskId) })

                Log.i(TAG, "Inserting reminders (${dto.reminders.size})...")
                reminderDao.insertReminders(dto.reminders.filter { reminder -> listInsertedTasks.map { it.id }.contains(reminder.parentId) })

                Log.i(TAG, "Inserting assessments (${dto.assessments.size})...")
                assessmentDao.insertAssessments(dto.assessments.filter { assessment -> listInsertedTasks.map { it.id }.contains(assessment.parentTaskId) })

                Log.i(TAG, "Database import completed successfully!")
            } catch (e: Exception) {
                Log.e(TAG, "Error occurred during database insertion", e)
                throw e
            }
        }

        result.onFailure { e ->
            Log.e(TAG, "Database import failed with error", e)
        }

        return result.map { }
    }
}