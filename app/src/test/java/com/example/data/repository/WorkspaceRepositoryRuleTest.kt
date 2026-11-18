package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WorkspaceRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun createProjectAndObserveFiles_authenticatedOwner_succeeds() = runBlocking {
        val aliceUid = signInTestUser(ALICE_EMAIL)
        val repository = WorkspaceRepository(firestore, auth)

        val projectId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createProject(
                name = "Neural IDE Core",
                description = "Cross-device Kotlin editor",
                language = "Kotlin",
                branch = "main",
                seedStarterFiles = true
            ).getOrThrow()
        }
        assertTrue(projectId.isNotEmpty())

        val emittedProjects = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeProjects(aliceUid).first { list -> list.any { it.id == projectId } }
        }
        assertTrue(emittedProjects.any { it.id == projectId })

        val emittedFiles = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeProjectFiles(projectId, aliceUid).first { it.isNotEmpty() }
        }
        assertTrue(emittedFiles.isNotEmpty())

        val snippetId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createCodeSnippet(
                title = "Coroutine Retry Helper",
                prefix = "!retry",
                language = "kotlin",
                category = "Coroutines",
                description = "Retry suspend block with backoff",
                code = "suspend fun <T> retry(block: suspend () -> T): T = block()"
            ).getOrThrow()
        }
        assertTrue(snippetId.isNotEmpty())

        val emittedSnippets = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeUserSnippets(aliceUid).first { list -> list.any { it.id == snippetId } }
        }
        assertTrue(emittedSnippets.any { it.id == snippetId })
    }

    @Test
    fun getProjectById_crossUserAccess_failsWithPermissionDenied() = runBlocking {
        signInTestUser(ALICE_EMAIL)
        val aliceRepo = WorkspaceRepository(firestore, auth)
        val projectId = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.createProject(
                name = "Private Repo",
                description = "Secret project",
                language = "Kotlin",
                branch = "main",
                seedStarterFiles = false
            ).getOrThrow()
        }

        signInTestUser(BOB_EMAIL)
        val bobRepo = WorkspaceRepository(firestore, auth)
        try {
            withTimeout(DEFAULT_TIMEOUT_MS) {
                bobRepo.getProjectById(projectId).getOrThrow()
            }
            fail("Expected FirebaseFirestoreException PERMISSION_DENIED for cross-user access")
        } catch (e: FirebaseFirestoreException) {
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
        }
    }

    @Test
    fun observeProjects_unauthenticatedUser_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val repository = WorkspaceRepository(firestore, auth)

        try {
            withTimeout(FLOW_TIMEOUT_MS) {
                repository.observeProjects("unauth_uid").first()
            }
            fail("Expected exception when observing projects while unauthenticated")
        } catch (e: Exception) {
            val firestoreException = e.unwrapFirestoreException()
            assertNotNull("Expected nested FirebaseFirestoreException, got $e", firestoreException)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, firestoreException?.code)
        }
    }

    private companion object {
        const val ALICE_EMAIL = "alice_ide@test.com"
        const val BOB_EMAIL = "bob_ide@test.com"
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 4000L
    }
}
