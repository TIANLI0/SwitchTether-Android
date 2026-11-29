package io.github.tianli0.switchtether

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.tianli0.switchtether.data.OutgoingJournal
import io.github.tianli0.switchtether.remote.protocol.SessionDetail
import io.github.tianli0.switchtether.security.AesGcmBlobCipher
import io.github.tianli0.switchtether.ui.sessions.OutgoingStatus
import io.github.tianli0.switchtether.ui.sessions.SessionDetailViewModel
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class OutgoingJournalTest {
    @get:Rule val folder = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()

    @Before fun mainDispatcher() = Dispatchers.setMain(dispatcher)
    @After fun resetDispatcher() = Dispatchers.resetMain()

    @Test
    fun aRestoredTextChecksTheCommandBeforeTheUserMayResendIt() = runTest(dispatcher) {
        val owner = OutgoingJournal.Pairing("desktop", "phone")
        val key = SecretKeySpec(ByteArray(32), "AES")
        fun journal() = OutgoingJournal(folder.root, AesGcmBlobCipher({ key })) { owner }
        val stored = OutgoingJournal.Text("original-command", "unsent draft", 17)
        journal().bind("s1")!!.put(stored)
        val repo = FakeSessionRepository().apply {
            detail = SessionDetail(summary(control = "full"), caps(send = "VERIFIED"), emptyList())
        }
        val reopened = journal()
        val vm = SessionDetailViewModel("s1", FakeConnection(), repo, FakeDrafts(), openJournal = reopened::bind)
        vm.state.first { it.canSend && it.outgoing.singleOrNull()?.status == OutgoingStatus.FAILED }
        assertEquals(listOf(stored.commandId), repo.statusQueries)
        assertTrue(repo.sent.isEmpty())
        assertEquals(stored.text, vm.state.value.outgoing.single().text)
        vm.retrySend(stored.commandId)
        vm.state.first { it.outgoing.singleOrNull()?.status == OutgoingStatus.DELIVERED }
        assertEquals(listOf(stored.commandId to stored.text), repo.sent)
        assertEquals(listOf(stored.commandId, stored.commandId), repo.statusQueries)
    }

    @Test
    fun aReplacementPairingCannotReadAnOldOutbox() = runTest(dispatcher) {
        val key = SecretKeySpec(ByteArray(32), "AES")
        var owner = OutgoingJournal.Pairing("desktop", "first")
        val journal = OutgoingJournal(folder.root, AesGcmBlobCipher({ key })) { owner }
        val before = journal.bind("s1")!!
        before.put(OutgoingJournal.Text("id", "private text", 0))
        owner = owner.copy(deviceId = "second")
        assertTrue(journal.bind("s1")!!.load().isEmpty())
        assertTrue(runCatching { before.load() }.isFailure)
    }
}
