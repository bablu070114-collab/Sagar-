package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.SagarDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  private lateinit var context: Context
  private lateinit var database: SagarDatabase

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, SagarDatabase::class.java)
      .allowMainThreadQueries()
      .build()
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun `read string from context`() {
    val appName = context.getString(R.string.app_name)
    assertEquals("Sagar", appName)
  }

  @Test
  fun `save reload rename and delete chat session`() = runTest {
    val dao = database.chatDao()
    val session = ChatSessionEntity(
      id = "session-1",
      title = "Ocean Physics",
      personaId = "balanced",
      previewText = "Why is the deep ocean dark?",
      createdAt = 1000L,
      updatedAt = 1000L
    )
    dao.upsertSession(session)

    val userMsg = ChatMessageEntity(
      id = "msg-1",
      sessionId = "session-1",
      role = ChatMessageEntity.ROLE_USER,
      text = "Why is the deep ocean dark?",
      timestamp = 1001L
    )
    val modelMsg = ChatMessageEntity(
      id = "msg-2",
      sessionId = "session-1",
      role = ChatMessageEntity.ROLE_MODEL,
      text = "Sunlight absorbs rapidly within the first 200 meters.",
      timestamp = 1002L
    )
    dao.insertMessage(userMsg)
    dao.insertMessage(modelMsg)

    val loadedSessions = dao.observeSessions().first()
    assertEquals(1, loadedSessions.size)
    assertEquals("Ocean Physics", loadedSessions.first().title)

    val loadedMessages = dao.observeMessagesForSession("session-1").first()
    assertEquals(2, loadedMessages.size)
    assertEquals(ChatMessageEntity.ROLE_MODEL, loadedMessages[1].role)

    dao.updateSessionTitle("session-1", "Deep Sea Optics", 2000L)
    assertEquals("Deep Sea Optics", dao.getSessionById("session-1")?.title)

    dao.deleteSessionById("session-1")
    assertTrue(dao.observeSessions().first().isEmpty())
    assertTrue(dao.observeMessagesForSession("session-1").first().isEmpty())
  }
}
