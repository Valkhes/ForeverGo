package app.gamenative.wow.debug

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageLogTest {
    private val main = "101 30 0:50 / /storage/emulated rw,nosuid,nodev shared:7 master:8 - fuse /dev/fuse rw,user_id=0"
    private val own = "102 101 254:9 /media/0/Android/data/my.app /storage/emulated/0/Android/data/my.app rw,nosuid - f2fs /dev/block/dm-9 rw"
    private val other = "103 101 254:9 /media/0/Android/data/secret.app /storage/emulated/0/Android/data/secret.app rw - f2fs /dev/block/dm-9 rw"
    private val card = "104 30 0:51 / /mnt/media_rw/12AB-34CD ro,nosuid - vfat /dev/block/vold/public:179,1 rw"

    private fun mounts(vararg lines: String) = StorageLog.mounts((lines.toList() + "20 1 254:1 / /data rw - f2fs /dev/block/dm-8 rw").joinToString("\n"), "my.app")

    @Test fun onlyStorageAndNoOtherAppOrCardIsNamed() = assertEquals(
        listOf(
            "/storage/emulated (fuse, rw)", "/storage/emulated/0/Android/data/[this app] (f2fs, rw)",
            "/storage/emulated/0/Android/data/[an app] (f2fs, rw)", "/mnt/media_rw/[sd card] (vfat, ro)",
        ),
        mounts(main, own, other, card).values.toList(),
    )

    @Test fun aPlaceMountedAnewIsGoneAndNew() {
        assertEquals(emptyList<String>(), StorageLog.changes(mounts(main, own), mounts(main, own)))
        assertEquals(
            listOf("unmounted: /storage/emulated/0/Android/data/[this app] (f2fs, rw), mount 102", "mounted: /storage/emulated/0/Android/data/[this app] (f2fs, rw), mount 202"),
            StorageLog.changes(mounts(main, own), mounts(main, own.replaceFirst("102", "202"))),
        )
        assertEquals(listOf("mount changed: /storage/emulated (fuse, rw) to /storage/emulated (fuse, ro), mount 101"), StorageLog.changes(mounts(main), mounts(main.replace("rw,nosuid", "ro,nosuid"))))
    }
}
