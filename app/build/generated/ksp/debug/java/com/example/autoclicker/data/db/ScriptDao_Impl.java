package com.example.autoclicker.data.db;

import android.database.Cursor;
import android.os.CancellationSignal;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.CoroutinesRoom;
import androidx.room.EntityDeletionOrUpdateAdapter;
import androidx.room.EntityInsertionAdapter;
import androidx.room.RoomDatabase;
import androidx.room.RoomSQLiteQuery;
import androidx.room.SharedSQLiteStatement;
import androidx.room.util.CursorUtil;
import androidx.room.util.DBUtil;
import androidx.sqlite.db.SupportSQLiteStatement;
import java.lang.Class;
import java.lang.Exception;
import java.lang.Long;
import java.lang.Object;
import java.lang.Override;
import java.lang.String;
import java.lang.SuppressWarnings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import javax.annotation.processing.Generated;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlinx.coroutines.flow.Flow;

@Generated("androidx.room.RoomProcessor")
@SuppressWarnings({"unchecked", "deprecation"})
public final class ScriptDao_Impl implements ScriptDao {
  private final RoomDatabase __db;

  private final EntityInsertionAdapter<ScriptEntity> __insertionAdapterOfScriptEntity;

  private final EntityDeletionOrUpdateAdapter<ScriptEntity> __deletionAdapterOfScriptEntity;

  private final SharedSQLiteStatement __preparedStmtOfRename;

  public ScriptDao_Impl(@NonNull final RoomDatabase __db) {
    this.__db = __db;
    this.__insertionAdapterOfScriptEntity = new EntityInsertionAdapter<ScriptEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "INSERT OR ABORT INTO `scripts` (`id`,`name`,`eventsJson`,`loopCount`,`intervalMs`,`createdAt`) VALUES (nullif(?, 0),?,?,?,?,?)";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final ScriptEntity entity) {
        statement.bindLong(1, entity.getId());
        statement.bindString(2, entity.getName());
        statement.bindString(3, entity.getEventsJson());
        statement.bindLong(4, entity.getLoopCount());
        statement.bindLong(5, entity.getIntervalMs());
        statement.bindLong(6, entity.getCreatedAt());
      }
    };
    this.__deletionAdapterOfScriptEntity = new EntityDeletionOrUpdateAdapter<ScriptEntity>(__db) {
      @Override
      @NonNull
      protected String createQuery() {
        return "DELETE FROM `scripts` WHERE `id` = ?";
      }

      @Override
      protected void bind(@NonNull final SupportSQLiteStatement statement,
          @NonNull final ScriptEntity entity) {
        statement.bindLong(1, entity.getId());
      }
    };
    this.__preparedStmtOfRename = new SharedSQLiteStatement(__db) {
      @Override
      @NonNull
      public String createQuery() {
        final String _query = "UPDATE scripts SET name = ? WHERE id = ?";
        return _query;
      }
    };
  }

  @Override
  public Object insert(final ScriptEntity script, final Continuation<? super Long> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Long>() {
      @Override
      @NonNull
      public Long call() throws Exception {
        __db.beginTransaction();
        try {
          final Long _result = __insertionAdapterOfScriptEntity.insertAndReturnId(script);
          __db.setTransactionSuccessful();
          return _result;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object delete(final ScriptEntity script, final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        __db.beginTransaction();
        try {
          __deletionAdapterOfScriptEntity.handle(script);
          __db.setTransactionSuccessful();
          return Unit.INSTANCE;
        } finally {
          __db.endTransaction();
        }
      }
    }, $completion);
  }

  @Override
  public Object rename(final long id, final String name,
      final Continuation<? super Unit> $completion) {
    return CoroutinesRoom.execute(__db, true, new Callable<Unit>() {
      @Override
      @NonNull
      public Unit call() throws Exception {
        final SupportSQLiteStatement _stmt = __preparedStmtOfRename.acquire();
        int _argIndex = 1;
        _stmt.bindString(_argIndex, name);
        _argIndex = 2;
        _stmt.bindLong(_argIndex, id);
        try {
          __db.beginTransaction();
          try {
            _stmt.executeUpdateDelete();
            __db.setTransactionSuccessful();
            return Unit.INSTANCE;
          } finally {
            __db.endTransaction();
          }
        } finally {
          __preparedStmtOfRename.release(_stmt);
        }
      }
    }, $completion);
  }

  @Override
  public Flow<List<ScriptEntity>> getAll() {
    final String _sql = "SELECT * FROM scripts ORDER BY createdAt DESC";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 0);
    return CoroutinesRoom.createFlow(__db, false, new String[] {"scripts"}, new Callable<List<ScriptEntity>>() {
      @Override
      @NonNull
      public List<ScriptEntity> call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfEventsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "eventsJson");
          final int _cursorIndexOfLoopCount = CursorUtil.getColumnIndexOrThrow(_cursor, "loopCount");
          final int _cursorIndexOfIntervalMs = CursorUtil.getColumnIndexOrThrow(_cursor, "intervalMs");
          final int _cursorIndexOfCreatedAt = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAt");
          final List<ScriptEntity> _result = new ArrayList<ScriptEntity>(_cursor.getCount());
          while (_cursor.moveToNext()) {
            final ScriptEntity _item;
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpName;
            _tmpName = _cursor.getString(_cursorIndexOfName);
            final String _tmpEventsJson;
            _tmpEventsJson = _cursor.getString(_cursorIndexOfEventsJson);
            final int _tmpLoopCount;
            _tmpLoopCount = _cursor.getInt(_cursorIndexOfLoopCount);
            final long _tmpIntervalMs;
            _tmpIntervalMs = _cursor.getLong(_cursorIndexOfIntervalMs);
            final long _tmpCreatedAt;
            _tmpCreatedAt = _cursor.getLong(_cursorIndexOfCreatedAt);
            _item = new ScriptEntity(_tmpId,_tmpName,_tmpEventsJson,_tmpLoopCount,_tmpIntervalMs,_tmpCreatedAt);
            _result.add(_item);
          }
          return _result;
        } finally {
          _cursor.close();
        }
      }

      @Override
      protected void finalize() {
        _statement.release();
      }
    });
  }

  @Override
  public Object getById(final long id, final Continuation<? super ScriptEntity> $completion) {
    final String _sql = "SELECT * FROM scripts WHERE id = ?";
    final RoomSQLiteQuery _statement = RoomSQLiteQuery.acquire(_sql, 1);
    int _argIndex = 1;
    _statement.bindLong(_argIndex, id);
    final CancellationSignal _cancellationSignal = DBUtil.createCancellationSignal();
    return CoroutinesRoom.execute(__db, false, _cancellationSignal, new Callable<ScriptEntity>() {
      @Override
      @Nullable
      public ScriptEntity call() throws Exception {
        final Cursor _cursor = DBUtil.query(__db, _statement, false, null);
        try {
          final int _cursorIndexOfId = CursorUtil.getColumnIndexOrThrow(_cursor, "id");
          final int _cursorIndexOfName = CursorUtil.getColumnIndexOrThrow(_cursor, "name");
          final int _cursorIndexOfEventsJson = CursorUtil.getColumnIndexOrThrow(_cursor, "eventsJson");
          final int _cursorIndexOfLoopCount = CursorUtil.getColumnIndexOrThrow(_cursor, "loopCount");
          final int _cursorIndexOfIntervalMs = CursorUtil.getColumnIndexOrThrow(_cursor, "intervalMs");
          final int _cursorIndexOfCreatedAt = CursorUtil.getColumnIndexOrThrow(_cursor, "createdAt");
          final ScriptEntity _result;
          if (_cursor.moveToFirst()) {
            final long _tmpId;
            _tmpId = _cursor.getLong(_cursorIndexOfId);
            final String _tmpName;
            _tmpName = _cursor.getString(_cursorIndexOfName);
            final String _tmpEventsJson;
            _tmpEventsJson = _cursor.getString(_cursorIndexOfEventsJson);
            final int _tmpLoopCount;
            _tmpLoopCount = _cursor.getInt(_cursorIndexOfLoopCount);
            final long _tmpIntervalMs;
            _tmpIntervalMs = _cursor.getLong(_cursorIndexOfIntervalMs);
            final long _tmpCreatedAt;
            _tmpCreatedAt = _cursor.getLong(_cursorIndexOfCreatedAt);
            _result = new ScriptEntity(_tmpId,_tmpName,_tmpEventsJson,_tmpLoopCount,_tmpIntervalMs,_tmpCreatedAt);
          } else {
            _result = null;
          }
          return _result;
        } finally {
          _cursor.close();
          _statement.release();
        }
      }
    }, $completion);
  }

  @NonNull
  public static List<Class<?>> getRequiredConverters() {
    return Collections.emptyList();
  }
}
