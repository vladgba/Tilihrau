package org.thunderdog.challegram.telegram;

import org.drinkless.tdlib.TdApi;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimal reflection-based serializer for generated TDLib objects.
 *
 * Every generated TdApi class is a plain data holder with public fields and a public no-arg
 * constructor, so an object graph can be stored into a byte array and restored without a
 * schema. This is used to keep a local copy of messages that the server later deletes or edits.
 */
public final class TdlibObjectSerializer {
  private static final int TAG_NULL = 0;
  private static final int TAG_OBJECT = 1;
  private static final int TAG_ARRAY = 2;
  private static final int TAG_STRING = 3;
  private static final int TAG_INT = 4;
  private static final int TAG_LONG = 5;
  private static final int TAG_BOOLEAN = 6;
  private static final int TAG_DOUBLE = 7;
  private static final int TAG_FLOAT = 8;
  private static final int TAG_BYTE = 9;
  private static final int TAG_SHORT = 10;

  private static final Comparator<Field> FIELD_COMPARATOR = (a, b) -> a.getName().compareTo(b.getName());
  private static final ConcurrentHashMap<Class<?>, Field[]> FIELD_CACHE = new ConcurrentHashMap<>();

  private TdlibObjectSerializer () { }

  public static byte[] toBytes (TdApi.Object object) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream(512);
    DataOutputStream out = new DataOutputStream(bytes);
    writeValue(out, object);
    out.flush();
    return bytes.toByteArray();
  }

  public static TdApi.Object fromBytes (byte[] data) throws IOException {
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
    Object value = readValue(in);
    if (!(value instanceof TdApi.Object)) {
      throw new IOException("Unexpected root type: " + (value != null ? value.getClass().getName() : "null"));
    }
    return (TdApi.Object) value;
  }

  private static void writeValue (DataOutputStream out, Object value) throws IOException {
    if (value == null) {
      out.writeByte(TAG_NULL);
      return;
    }
    Class<?> type = value.getClass();
    if (value instanceof TdApi.Object) {
      out.writeByte(TAG_OBJECT);
      writeString(out, type.getName());
      Field[] fields = fieldsOf(type);
      for (Field field : fields) {
        Object fieldValue;
        try {
          fieldValue = field.get(value);
        } catch (IllegalAccessException e) {
          throw new IOException("Cannot read field " + type.getName() + "." + field.getName(), e);
        }
        writeValue(out, fieldValue);
      }
    } else if (type.isArray()) {
      out.writeByte(TAG_ARRAY);
      writeString(out, type.getComponentType().getName());
      int length = Array.getLength(value);
      out.writeInt(length);
      for (int i = 0; i < length; i++) {
        writeValue(out, Array.get(value, i));
      }
    } else if (value instanceof String) {
      out.writeByte(TAG_STRING);
      writeString(out, (String) value);
    } else if (value instanceof Integer) {
      out.writeByte(TAG_INT);
      out.writeInt((Integer) value);
    } else if (value instanceof Long) {
      out.writeByte(TAG_LONG);
      out.writeLong((Long) value);
    } else if (value instanceof Boolean) {
      out.writeByte(TAG_BOOLEAN);
      out.writeBoolean((Boolean) value);
    } else if (value instanceof Double) {
      out.writeByte(TAG_DOUBLE);
      out.writeDouble((Double) value);
    } else if (value instanceof Float) {
      out.writeByte(TAG_FLOAT);
      out.writeFloat((Float) value);
    } else if (value instanceof Byte) {
      out.writeByte(TAG_BYTE);
      out.writeByte((Byte) value);
    } else if (value instanceof Short) {
      out.writeByte(TAG_SHORT);
      out.writeShort((Short) value);
    } else {
      throw new IOException("Unsupported value type: " + type.getName());
    }
  }

  private static Field[] fieldsOf (Class<?> type) {
    Field[] cached = FIELD_CACHE.get(type);
    if (cached != null) {
      return cached;
    }
    Field[] fields = type.getFields();
    ArrayList<Field> list = new ArrayList<>(fields.length);
    for (Field field : fields) {
      if (!Modifier.isStatic(field.getModifiers())) {
        list.add(field);
      }
    }
    Field[] result = list.toArray(new Field[0]);
    Arrays.sort(result, FIELD_COMPARATOR);
    FIELD_CACHE.put(type, result);
    return result;
  }

  private static void writeString (DataOutputStream out, String value) throws IOException {
    byte[] bytes = value.getBytes("UTF-8");
    out.writeInt(bytes.length);
    out.write(bytes);
  }

  private static String readString (DataInputStream in) throws IOException {
    int length = in.readInt();
    if (length < 0 || length > (1 << 20)) {
      throw new IOException("Invalid string length: " + length);
    }
    byte[] bytes = new byte[length];
    in.readFully(bytes);
    return new String(bytes, "UTF-8");
  }

  private static Class<?> classForName (String name) {
    switch (name) {
      case "int": return int.class;
      case "long": return long.class;
      case "boolean": return boolean.class;
      case "byte": return byte.class;
      case "short": return short.class;
      case "char": return char.class;
      case "float": return float.class;
      case "double": return double.class;
      default:
        try {
          return Class.forName(name);
        } catch (ClassNotFoundException e) {
          return null;
        }
    }
  }

  private static Object readValue (DataInputStream in) throws IOException {
    int tag = in.readByte();
    switch (tag) {
      case TAG_NULL:
        return null;
      case TAG_OBJECT: {
        String className = readString(in);
        Class<?> type;
        try {
          type = Class.forName(className);
        } catch (ClassNotFoundException e) {
          throw new IOException("Unknown class " + className, e);
        }
        Object result;
        try {
          result = type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
          throw new IOException("Cannot instantiate " + className, e);
        }
        Field[] fields = fieldsOf(type);
        for (Field field : fields) {
          Object fieldValue = readValue(in);
          try {
            field.set(result, fieldValue);
          } catch (IllegalAccessException e) {
            throw new IOException("Cannot write field " + className + "." + field.getName(), e);
          }
        }
        return result;
      }
      case TAG_ARRAY: {
        String componentClassName = readString(in);
        Class<?> componentType = classForName(componentClassName);
        if (componentType == null) {
          throw new IOException("Unknown array component " + componentClassName);
        }
        int length = in.readInt();
        Object array = Array.newInstance(componentType, length);
        for (int i = 0; i < length; i++) {
          Array.set(array, i, readValue(in));
        }
        return array;
      }
      case TAG_STRING:
        return readString(in);
      case TAG_INT:
        return in.readInt();
      case TAG_LONG:
        return in.readLong();
      case TAG_BOOLEAN:
        return in.readBoolean();
      case TAG_DOUBLE:
        return in.readDouble();
      case TAG_FLOAT:
        return in.readFloat();
      case TAG_BYTE:
        return in.readByte();
      case TAG_SHORT:
        return in.readShort();
      default:
        throw new IOException("Unknown tag: " + tag);
    }
  }
}
