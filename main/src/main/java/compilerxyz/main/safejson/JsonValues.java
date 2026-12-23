package compilerxyz.main.safejson;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import compilerxyz.prelude.util.IList;
import compilerxyz.prelude.util.IOrderedMap;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigInteger;

public final class JsonValues {
    private JsonValues() {}

    public static void encode(JsonWriter writer, JsonValue value) throws IOException {
        switch (value) {
            case JsonValueNull json -> writer.nullValue();
            case JsonValueBoolean json -> writer.value(json.value());
            case JsonValueNumberInt json -> writer.value(json.value());
            case JsonValueNumberFloat json -> writer.value(json.value());
            case JsonValueString json -> writer.value(json.value());
            case JsonValueArray json -> {
                writer.beginArray();
                for (var element : json.view()) {
                    encode(writer, element);
                }
                writer.endArray();
            }
            case JsonValueObject json -> {
                writer.beginObject();
                for (var entry : json.view()) {
                    writer.name(entry.getKey());
                    encode(writer, entry.getValue());
                }
                writer.endObject();
            }
        }
    }

    public static JsonValue parse(String text) throws IOException {
        var reader = new JsonReader(new StringReader(text));
        var value = decode(reader, Json.FieldPath.root());
        if (reader.peek() != JsonToken.END_DOCUMENT) {
            throw new IOException("trailing content after the JSON document");
        }
        return value;
    }

    public static JsonValue decode(JsonReader reader, Json.FieldPath path) throws IOException {
        return switch (reader.peek()) {
            case NULL -> {
                reader.nextNull();
                yield new JsonValueNull();
            }
            case BOOLEAN -> new JsonValueBoolean(reader.nextBoolean());
            case NUMBER -> {
                var text = reader.nextString();
                if (text.contains(".") || text.contains("e") || text.contains("E")) {
                    yield new JsonValueNumberFloat(Double.parseDouble(text));
                }
                yield new JsonValueNumberInt(Long.parseLong(text));
            }
            case STRING -> new JsonValueString(reader.nextString());
            case BEGIN_ARRAY -> {
                reader.beginArray();
                var elements = new TList<JsonValue>();
                var index = 0;
                while (reader.hasNext()) {
                    elements.add(decode(reader, path.index(index++)));
                }
                reader.endArray();
                yield new JsonValueArray(elements);
            }
            case BEGIN_OBJECT -> {
                reader.beginObject();
                var entries = new TOrderedMap<String, JsonValue>();
                while (reader.hasNext()) {
                    var key = reader.nextName();
                    entries.put(key, decode(reader, path.field("[\"" + key + "\"]")));
                }
                reader.endObject();
                yield new JsonValueObject(entries);
            }
            default -> throw new Json.DeserializationException("Unexpected token: " + reader.peek(), path);
        };
    }

    public static long numberInt(JsonValue value, Json.FieldPath path) {
        return switch (value) {
            case JsonValueNumberInt n -> n.value();
            default -> throw new Json.DeserializationException("Expected integer, got " + kind(value), path);
        };
    }

    public static BigInteger bigInteger(JsonValue value, Json.FieldPath path) {
        var text = string(value, path);
        try {
            return new BigInteger(text);
        } catch (NumberFormatException e) {
            throw new Json.DeserializationException("Expected a decimal integer, got '" + text + "'", path, e);
        }
    }

    public static String string(JsonValue value, Json.FieldPath path) {
        return switch (value) {
            case JsonValueString s -> s.value();
            default -> throw new Json.DeserializationException("Expected string, got " + kind(value), path);
        };
    }

    public static boolean bool(JsonValue value, Json.FieldPath path) {
        return switch (value) {
            case JsonValueBoolean b -> b.value();
            default -> throw new Json.DeserializationException("Expected boolean, got " + kind(value), path);
        };
    }

    public static IList<JsonValue> array(JsonValue value, Json.FieldPath path) {
        return switch (value) {
            case JsonValueArray a -> a.view();
            default -> throw new Json.DeserializationException("Expected array, got " + kind(value), path);
        };
    }

    public static IOrderedMap<String, JsonValue> object(JsonValue value, Json.FieldPath path) {
        return switch (value) {
            case JsonValueObject o -> o.view();
            default -> throw new Json.DeserializationException("Expected object, got " + kind(value), path);
        };
    }

    private static String kind(JsonValue value) {
        return switch (value) {
            case JsonValueNull jsonValue -> "null";
            case JsonValueBoolean jsonValue -> "boolean";
            case JsonValueNumberInt jsonValue -> "integer";
            case JsonValueNumberFloat jsonValue -> "float";
            case JsonValueString jsonValue -> "string";
            case JsonValueArray jsonValue -> "array";
            case JsonValueObject jsonValue -> "object";
        };
    }

    public static boolean equal(JsonValue a, JsonValue b) {
        return switch (a) {
            case JsonValueArray x ->
                switch (b) {
                    case JsonValueArray y -> {
                        if (x.elements().size() != y.elements().size()) yield false;
                        for (int i = 0; i < x.elements().size(); i++) {
                            if (!equal(x.elements().get(i), y.elements().get(i))) yield false;
                        }
                        yield true;
                    }
                    default -> false;
                };
            case JsonValueObject x ->
                switch (b) {
                    case JsonValueObject y -> {
                        if (x.keys().size() != y.keys().size()) yield false;
                        for (var key : x.keys()) {
                            var theirs = y.get(key);
                            if (theirs.optIsNone() || !equal(x.get(key).optUnwrap(), theirs.optUnwrap())) yield false;
                        }
                        yield true;
                    }
                    default -> false;
                };
            case JsonValueString x -> x.equals(b);
            case JsonValueNumberInt x -> x.equals(b);
            case JsonValueNumberFloat x -> x.equals(b);
            case JsonValueBoolean x -> x.equals(b);
            case JsonValueNull x -> x.equals(b);
        };
    }

    public static String serialize(JsonValue value) {
        try {
            var writer = new StringWriter();
            var jsonWriter = new JsonWriter(writer);
            jsonWriter.setSerializeNulls(true);
            jsonWriter.setIndent("");
            encode(jsonWriter, value);
            jsonWriter.close();
            return writer.toString();
        } catch (IOException e) {
            throw new AssertionError("In-memory IO failed", e);
        }
    }
}
