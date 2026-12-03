package com.admoss.movora.core.storage

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.jupiter.api.Test

class StorageVolumesTest {
    @Test fun volumeIsTheTextBeforeTheFirstColon() {
        assertEquals("primary", StorageVolumes.volumeIdOf("primary:Movies"))
        assertEquals("A1B2-C3D4", StorageVolumes.volumeIdOf("A1B2-C3D4:Video/Shows"))
        assertEquals("home", StorageVolumes.volumeIdOf("home:"))
    }

    @Test fun rawProviderPathsAreRecognised() {
        assertEquals("raw", StorageVolumes.volumeIdOf("raw:/storage/emulated/0/Movies"))
    }

    @Test fun idsWithoutAColonOrWithAnEmptyVolumeAreUnknown() {
        assertNull(StorageVolumes.volumeIdOf("noColon"))
        assertNull(StorageVolumes.volumeIdOf(":x"))
        assertNull(StorageVolumes.volumeIdOf(""))
    }

    @Test fun primaryIsTheBuiltInStorageAndOthersAreRemovable() {
        assertEquals(true, StorageVolumes.isPrimary("primary"))
        assertEquals(false, StorageVolumes.isPrimary("A1B2-C3D4"))
    }
}
