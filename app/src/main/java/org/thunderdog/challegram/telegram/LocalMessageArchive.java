package org.thunderdog.challegram.telegram;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import androidx.collection.LongSparseArray;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.tool.UI;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local on-device copy of messages, kept independently of TDLib.
 *
 * Every message the client receives is stored once, before any edit or deletion happens.
 * The stored copy is later used to keep deleted messages visible (with a "deleted" label)
 * and to preserve the original text of edited messages.
 *
 * Test-only feature. Uses the plain Android SQLite API, one database per account.
 */
public final class LocalMessageArchive {
  public static final int STATE_NONE = 0;
  public static final int STATE_DELETED = 1;
  public static final int STATE_EDITED = 2;

  private static final int MAX_UNFLAGGED_TOTAL = 20000;
  private static final int PRUNE_EVERY_INSERTS = 500;

  private final Helper helper;
  private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
    Thread thread = new Thread(r, "LocalMessageArchive");
    thread.setDaemon(true);
    return thread;
  });
  private int insertsSincePrune;

  public LocalMessageArchive (int accountId) {
    this.helper = new Helper(UI.getContext(), "tgx_archive" + (accountId == 0 ? "" : String.valueOf(accountId)) + ".db");
  }

  public static final class ArchivedMessage {
    public final TdApi.Message message;
    public final boolean deleted, edited;

    ArchivedMessage (TdApi.Message message, boolean deleted, boolean edited) {
      this.message = message;
      this.deleted = deleted;
      this.edited = edited;
    }
  }

  public static final class MergedChunk {
    public final TdApi.Message[] messages;
    public final LongSparseArray<Integer> states;

    MergedChunk (TdApi.Message[] messages, LongSparseArray<Integer> states) {
      this.messages = messages;
      this.states = states;
    }
  }

  // Writing (background)

  public void archive (@NonNull TdApi.Message[] messages) {
    if (messages.length == 0) {
      return;
    }
    executor.execute(() -> {
      SQLiteDatabase db = helper.getWritableDatabase();
      db.beginTransaction();
      try {
        for (TdApi.Message message : messages) {
          if (message == null || message.chatId == 0 || message.id == 0) {
            continue;
          }
          byte[] data;
          try {
            data = TdlibObjectSerializer.toBytes(message);
          } catch (Throwable t) {
            continue;
          }
          ContentValues values = new ContentValues(4);
          values.put("chat_id", message.chatId);
          values.put("message_id", message.id);
          values.put("date", message.date);
          values.put("data", data);
          db.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE);
        }
        db.setTransactionSuccessful();
      } finally {
        db.endTransaction();
      }
      maybePrune(db);
    });
  }

  public void archive (@NonNull TdApi.Message message) {
    archive(new TdApi.Message[] {message});
  }

  public void markDeleted (long chatId, @NonNull long[] messageIds) {
    mark(chatId, messageIds, "deleted");
  }

  public void markEdited (long chatId, @NonNull long[] messageIds) {
    mark(chatId, messageIds, "edited");
  }

  private void mark (long chatId, long[] messageIds, String column) {
    if (messageIds.length == 0) {
      return;
    }
    executor.execute(() -> {
      SQLiteDatabase db = helper.getWritableDatabase();
      db.beginTransaction();
      try {
        ContentValues values = new ContentValues(1);
        for (long messageId : messageIds) {
          values.put(column, 1);
          db.update("messages", values, "chat_id = ? AND message_id = ?", new String[] {String.valueOf(chatId), String.valueOf(messageId)});
        }
        db.setTransactionSuccessful();
      } finally {
        db.endTransaction();
      }
    });
  }

  private void maybePrune (SQLiteDatabase db) {
    if (++insertsSincePrune < PRUNE_EVERY_INSERTS) {
      return;
    }
    insertsSincePrune = 0;
    // Keep the newest messages; never drop messages that carry a local mark.
    db.execSQL("DELETE FROM messages WHERE deleted = 0 AND edited = 0 AND rowid NOT IN (" +
      "SELECT rowid FROM messages WHERE deleted = 0 AND edited = 0 ORDER BY date DESC LIMIT " + MAX_UNFLAGGED_TOTAL + ")");
  }

  // Reading (synchronous, used while building the chat history)

  public boolean contains (long chatId, long messageId) {
    SQLiteDatabase db = helper.getReadableDatabase();
    try (Cursor cursor = db.query("messages", new String[] {"message_id"}, "chat_id = ? AND message_id = ?",
      new String[] {String.valueOf(chatId), String.valueOf(messageId)}, null, null, null)) {
      return cursor.moveToFirst();
    }
  }

  public @Nullable TdApi.Message load (long chatId, long messageId) {
    SQLiteDatabase db = helper.getReadableDatabase();
    try (Cursor cursor = db.query("messages", new String[] {"data"}, "chat_id = ? AND message_id = ?",
      new String[] {String.valueOf(chatId), String.valueOf(messageId)}, null, null, null)) {
      if (cursor.moveToFirst()) {
        return deserialize(cursor.getBlob(0));
      }
    }
    return null;
  }

  /**
   * Merges archived messages into a freshly loaded history chunk.
   *
   * @param bottom true when the chunk is the newest part of the chat, false when older messages are loaded on top
   */
  public MergedChunk mergeHistory (long chatId, @NonNull TdApi.Message[] chunk, boolean bottom) {
    archive(chunk);
    if (chunk.length == 0) {
      return new MergedChunk(chunk, new LongSparseArray<>());
    }
    long minId = chunk[chunk.length - 1].id;
    long maxId = chunk[0].id;
    if (minId > maxId) {
      long tmp = minId;
      minId = maxId;
      maxId = tmp;
    }

    String selection = "chat_id = ? AND (deleted = 1 OR edited = 1) AND message_id " + (bottom ? ">= ?" : "<= ?");
    String[] args = new String[] {String.valueOf(chatId), String.valueOf(bottom ? minId : maxId)};

    LongSparseArray<ArchivedMessage> archived = new LongSparseArray<>();
    SQLiteDatabase db = helper.getReadableDatabase();
    try (Cursor cursor = db.query("messages", new String[] {"message_id", "data", "deleted", "edited"},
      selection, args, null, null, "message_id DESC")) {
      while (cursor.moveToNext()) {
        TdApi.Message message = deserialize(cursor.getBlob(1));
        if (message != null) {
          archived.put(cursor.getLong(0), new ArchivedMessage(message, cursor.getInt(2) != 0, cursor.getInt(3) != 0));
        }
      }
    }

    if (archived.size() == 0) {
      LongSparseArray<Integer> states = new LongSparseArray<>();
      return new MergedChunk(chunk, states);
    }

    LongSparseArray<TdApi.Message> chunkById = new LongSparseArray<>(chunk.length);
    for (TdApi.Message message : chunk) {
      chunkById.put(message.id, message);
    }

    LongSparseArray<Integer> states = new LongSparseArray<>();
    ArrayList<TdApi.Message> merged = new ArrayList<>(chunk.length + archived.size());
    for (TdApi.Message message : chunk) {
      ArchivedMessage replacement = archived.get(message.id);
      if (replacement != null) {
        if (replacement.deleted) {
          // The deletion wins: keep the original content and mark the message as deleted.
          TdApi.Message original = replacement.message;
          if (replacement.edited) {
            original.editDate = message.editDate != 0 ? message.editDate : message.date + 1;
          }
          merged.add(original);
          states.put(original.id, STATE_DELETED);
          continue;
        }
        if (replacement.edited) {
          // Keep the originally received content, but preserve the edit marker.
          TdApi.Message original = replacement.message;
          original.editDate = message.editDate != 0 ? message.editDate : message.date + 1;
          merged.add(original);
          states.put(original.id, STATE_EDITED);
          continue;
        }
      }
      merged.add(message);
    }
    for (int i = 0; i < archived.size(); i++) {
      long id = archived.keyAt(i);
      if (chunkById.get(id) != null) {
        continue;
      }
      ArchivedMessage message = archived.valueAt(i);
      if (message.deleted) {
        if (message.edited) {
          message.message.editDate = message.message.date + 1;
        }
        merged.add(message.message);
        states.put(id, STATE_DELETED);
      } else if (message.edited) {
        message.message.editDate = message.message.date + 1;
        merged.add(message.message);
        states.put(id, STATE_EDITED);
      }
    }

    Collections.sort(merged, (a, b) -> Long.compare(b.id, a.id));
    return new MergedChunk(merged.toArray(new TdApi.Message[0]), states);
  }

  private static @Nullable TdApi.Message deserialize (byte[] data) {
    try {
      TdApi.Object object = TdlibObjectSerializer.fromBytes(data);
      return object instanceof TdApi.Message ? (TdApi.Message) object : null;
    } catch (Throwable t) {
      return null;
    }
  }

  private static final class Helper extends SQLiteOpenHelper {
    Helper (Context context, String name) {
      super(context, name, null, 1);
      setWriteAheadLoggingEnabled(true);
    }

    @Override
    public void onConfigure (SQLiteDatabase db) {
      db.setForeignKeyConstraintsEnabled(false);
    }

    @Override
    public void onCreate (SQLiteDatabase db) {
      db.execSQL("CREATE TABLE messages (" +
        "chat_id INTEGER NOT NULL," +
        "message_id INTEGER NOT NULL," +
        "date INTEGER NOT NULL," +
        "data BLOB NOT NULL," +
        "deleted INTEGER NOT NULL DEFAULT 0," +
        "edited INTEGER NOT NULL DEFAULT 0," +
        "PRIMARY KEY (chat_id, message_id))");
    }

    @Override
    public void onUpgrade (SQLiteDatabase db, int oldVersion, int newVersion) {
      db.execSQL("DROP TABLE IF EXISTS messages");
      onCreate(db);
    }
  }
}
