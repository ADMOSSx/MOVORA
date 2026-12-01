package com.admoss.movora.core.storage

import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class ProbeEvaluatorTest {
    private val good = ProbeObservations(
        canCreate = true, canWriteBack = true, canDelete = true, flagRename = true, nameKept = true,
        randomAccessOk = true, renameOk = true, renameVerifiedByListing = true, collision = CollisionBehavior.FAILS,
    )

    @Test fun everythingPassingIsDirect() = assertEquals(StorageMode.DIRECT, ProbeEvaluator.evaluate(good))

    @Test fun renameCallFailingAndNotVerifiedIsStaged() {
        assertEquals(StorageMode.STAGED, ProbeEvaluator.evaluate(good.copy(renameOk = false, renameVerifiedByListing = false)))
    }

    @Test fun renameThatReturnsNothingButVerifiesByListingIsStillDirect() {
        assertEquals(StorageMode.DIRECT, ProbeEvaluator.evaluate(good.copy(renameOk = false, renameVerifiedByListing = true)))
    }

    @Test fun renameThatReportsSuccessButIsNotVerifiedIsStaged() {
        assertEquals(StorageMode.STAGED, ProbeEvaluator.evaluate(good.copy(renameOk = true, renameVerifiedByListing = false)))
    }

    @Test fun providerThatAdvertisesNoRenameIsStaged() {
        assertEquals(StorageMode.STAGED, ProbeEvaluator.evaluate(good.copy(flagRename = false)))
    }

    @Test fun providerThatChangesTheRequestedNameIsStaged() {
        assertEquals(StorageMode.STAGED, ProbeEvaluator.evaluate(good.copy(nameKept = false)))
    }

    @Test fun nonSeekableProviderIsStaged() {
        assertEquals(StorageMode.STAGED, ProbeEvaluator.evaluate(good.copy(randomAccessOk = false)))
    }

    @Test fun folderThatCannotCreateWriteOrDeleteIsRejected() {
        assertEquals(StorageMode.REJECTED, ProbeEvaluator.evaluate(good.copy(canCreate = false)))
        assertEquals(StorageMode.REJECTED, ProbeEvaluator.evaluate(good.copy(canWriteBack = false)))
        assertEquals(StorageMode.REJECTED, ProbeEvaluator.evaluate(good.copy(canDelete = false)))
    }

    @Test fun rejectionWinsOverEverythingElse() {
        assertEquals(StorageMode.REJECTED, ProbeEvaluator.evaluate(good.copy(canCreate = false, randomAccessOk = false, flagRename = false)))
    }

    @Test fun collisionBehaviourNeverChangesTheMode() {
        for (c in CollisionBehavior.values()) assertEquals(StorageMode.DIRECT, ProbeEvaluator.evaluate(good.copy(collision = c)), "$c")
    }
}
