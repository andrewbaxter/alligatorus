package compilerxyz.main.langhelp.tools;

import com.github.luben.zstd.ZstdInputStream;
import com.github.luben.zstd.ZstdOutputStream;
import com.google.gson.stream.JsonWriter;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumber;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.main.safejson.JsonValues;
import compilerxyz.main.syntax.SourceSpecAbsolute;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TOrderedMap;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class ToolApply {
    private ToolApply() {}

    private static final int ZSTD_LEVEL = 12;

    private sealed interface Segment {
        record Key(String key) implements Segment {}

        record Index(int index) implements Segment {}

        record Slice(int begin, int end) implements Segment {}
    }

    public static Result<TList<String>, String> apply(TList<ToolEdit> edits) {
        var files = new TOrderedMap<String, TList<ToolEdit>>();
        for (var edit : edits) {
            switch (edit.source()) {
                case SourceSpecAbsolute.Local source -> {
                    if (!files.containsKey(source.path())) files.put(source.path(), new TList<>());
                    files.getOpt(source.path()).optUnwrap().add(edit);
                }
                case SourceSpecAbsolute.Remote source -> {
                    return Result.err("a tool edit is in a remote module: " + source.sourceSpecAbsoluteSpecKey());
                }
                case SourceSpecAbsolute.Virtual source -> {
                    return Result.err("a tool edit is in a virtual module: " + source.sourceSpecAbsoluteSpecKey());
                }
            }
        }
        var written = new TOrderedMap<String, byte[]>();
        for (var file : files.keySet()) {
            JsonValue root;
            byte[] bytes;
            boolean compressed;
            try {
                bytes = Files.readAllBytes(Path.of(file));
                compressed = bytes.length >= 4
                        && bytes[0] == (byte) 0x28
                        && bytes[1] == (byte) 0xB5
                        && bytes[2] == (byte) 0x2F
                        && bytes[3] == (byte) 0xFD;
                String text;
                if (compressed) {
                    try (var in = new ZstdInputStream(new ByteArrayInputStream(bytes))) {
                        text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    }
                } else {
                    text = new String(bytes, StandardCharsets.UTF_8);
                }
                root = JsonValues.parse(text);
            } catch (IOException e) {
                return Result.err("cannot read " + file + ": " + e.getMessage());
            }
            for (var edit : files.getOpt(file).optUnwrap()) {
                var segments = new TList<Segment>();
                var at = 0;
                while (at < edit.path().length()) {
                    var c = edit.path().charAt(at);
                    if (c == '.') {
                        var end = at + 1;
                        while (end < edit.path().length()
                                && edit.path().charAt(end) != '.'
                                && edit.path().charAt(end) != '[') end++;
                        if (end == at + 1) return Result.err(file + ": empty key in path " + edit.path());
                        segments.add(new Segment.Key(edit.path().substring(at + 1, end)));
                        at = end;
                    } else if (c == '[') {
                        var end = edit.path().indexOf(']', at);
                        if (end < 0) return Result.err(file + ": unclosed `[` in path " + edit.path());
                        var inner = edit.path().substring(at + 1, end);
                        var colon = inner.indexOf(':');
                        try {
                            if (colon < 0) {
                                segments.add(new Segment.Index(Integer.parseInt(inner)));
                            } else {
                                segments.add(new Segment.Slice(
                                        Integer.parseInt(inner.substring(0, colon)),
                                        Integer.parseInt(inner.substring(colon + 1))));
                            }
                        } catch (NumberFormatException e) {
                            return Result.err(file + ": bad index `" + inner + "` in path " + edit.path());
                        }
                        at = end + 1;
                    } else {
                        return Result.err(file + ": unexpected `" + c + "` in path " + edit.path());
                    }
                }
                for (int i = 0; i + 1 < segments.size(); i++) {
                    switch (segments.get(i)) {
                        case Segment.Slice segment -> {
                            return Result.err(file + ": a slice is only valid at the end of path " + edit.path());
                        }
                        case Segment.Key segment -> {}
                        case Segment.Index segment -> {}
                    }
                }
                if (edit.expr().optIsSome()) {
                    var found = idPath(root, edit.expr().optUnwrap());
                    if (found.optIsNone()) {
                        return Result.err(file + " has no expression with id "
                                + edit.expr().optUnwrap());
                    }
                    var full = new TList<Segment>();
                    full.addAll(found.optUnwrap());
                    full.addAll(segments);
                    segments = full;
                }
                switch (replace(root, segments, 0, edit.value())) {
                    case Result.Err<JsonValue, String> result -> {
                        return Result.err(file + ": " + result.error() + " (at " + edit.path() + ")");
                    }
                    case Result.Ok<JsonValue, String> result -> root = result.value();
                }
            }
            var out = new ByteArrayOutputStream();
            try {
                var sink = compressed ? new ZstdOutputStream(out, ZSTD_LEVEL) : out;
                try (var writer = new JsonWriter(new OutputStreamWriter(sink, StandardCharsets.UTF_8))) {
                    JsonValues.encode(writer, root);
                }
            } catch (IOException e) {
                throw new AssertionError("In-memory IO failed", e);
            }
            written.put(file, out.toByteArray());
        }
        for (var file : written.keySet()) {
            var target = Path.of(file);
            var temp = target.resolveSibling(target.getFileName() + ".at_tool_tmp");
            try {
                Files.write(temp, written.getOpt(file).optUnwrap());
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                return Result.err("cannot write " + file + ": " + e.getMessage());
            }
        }
        return Result.ok(TList.from(written.keySet()));
    }

    private static Opt<TList<Segment>> idPath(JsonValue value, long id) {
        switch (value) {
            case JsonValueObject json -> {
                if (json.get("id")
                        .optMap(own -> JsonValues.equal(own, new JsonValueNumberInt(id)))
                        .optUnwrapOr(false)) {
                    return Opt.some(new TList<>());
                }
                for (var key : json.keys()) {
                    var below = idPath(json.get(key).optUnwrap(), id);
                    if (below.optIsSome()) {
                        var path = new TList<Segment>();
                        path.add(new Segment.Key(key));
                        path.addAll(below.optUnwrap());
                        return Opt.some(path);
                    }
                }
                return Opt.none();
            }
            case JsonValueArray json -> {
                for (int i = 0; i < json.len(); i++) {
                    var below = idPath(json.get(i), id);
                    if (below.optIsSome()) {
                        var path = new TList<Segment>();
                        path.add(new Segment.Index(i));
                        path.addAll(below.optUnwrap());
                        return Opt.some(path);
                    }
                }
                return Opt.none();
            }
            case JsonValueString json -> {
                return Opt.none();
            }
            case JsonValueNumber json -> {
                return Opt.none();
            }
            case JsonValueBoolean json -> {
                return Opt.none();
            }
            case JsonValueNull json -> {
                return Opt.none();
            }
        }
    }

    private static void idsCount(JsonValue value, TMap<Long, Integer> counts) {
        switch (value) {
            case JsonValueObject json -> {
                for (var key : json.keys()) {
                    var child = json.get(key).optUnwrap();
                    switch (child) {
                        case JsonValueNumberInt childJson -> {
                            if (key.equals("id")) {
                                counts.put(
                                        childJson.value(),
                                        counts.getOpt(childJson.value()).optUnwrapOr(0) + 1);
                            }
                        }
                        case JsonValueObject childJson -> idsCount(childJson, counts);
                        case JsonValueArray childJson -> idsCount(childJson, counts);
                        case JsonValueString childJson -> {}
                        case JsonValueNumber childJson -> {}
                        case JsonValueBoolean childJson -> {}
                        case JsonValueNull childJson -> {}
                    }
                }
            }
            case JsonValueArray json -> {
                for (var element : json.elements()) idsCount(element, counts);
            }
            case JsonValueString json -> {}
            case JsonValueNumber json -> {}
            case JsonValueBoolean json -> {}
            case JsonValueNull json -> {}
        }
    }

    private static JsonValue idsAssign(JsonValue value, TMap<Long, Integer> taken, long[] next) {
        switch (value) {
            case JsonValueObject json -> {
                var entries = new TOrderedMap<String, JsonValue>();
                for (var key : json.keys()) {
                    var child = json.get(key).optUnwrap();
                    switch (child) {
                        case JsonValueNumberInt childJson -> {
                            if (key.equals("id")) {
                                var id = childJson.value();
                                if (id < 0 || taken.getOpt(id).optUnwrapOr(0) > 0) id = next[0]++;
                                taken.put(id, 1);
                                entries.put(key, new JsonValueNumberInt(id));
                            } else {
                                entries.put(key, child);
                            }
                        }
                        case JsonValueObject childJson -> entries.put(key, idsAssign(childJson, taken, next));
                        case JsonValueArray childJson -> entries.put(key, idsAssign(childJson, taken, next));
                        case JsonValueString childJson -> entries.put(key, child);
                        case JsonValueNumber childJson -> entries.put(key, child);
                        case JsonValueBoolean childJson -> entries.put(key, child);
                        case JsonValueNull childJson -> entries.put(key, child);
                    }
                }
                return new JsonValueObject(entries);
            }
            case JsonValueArray json -> {
                var elements = new TList<JsonValue>();
                for (var element : json.elements()) elements.add(idsAssign(element, taken, next));
                return new JsonValueArray(elements);
            }
            case JsonValueString json -> {
                return value;
            }
            case JsonValueNumber json -> {
                return value;
            }
            case JsonValueBoolean json -> {
                return value;
            }
            case JsonValueNull json -> {
                return value;
            }
        }
    }

    private static Result<JsonValue, String> replace(
            JsonValue root, TList<Segment> segments, int depth, JsonValue value) {
        if (depth == 0) {
            Opt<JsonValue> old = Opt.some(root);
            for (var segment : segments) {
                old = old.optMap(at -> switch (segment) {
                            case Segment.Key segmentKey ->
                                switch (at) {
                                    case JsonValueObject json -> json.get(segmentKey.key());
                                    case JsonValueArray json -> Opt.<JsonValue>none();
                                    case JsonValueString json -> Opt.<JsonValue>none();
                                    case JsonValueNumber json -> Opt.<JsonValue>none();
                                    case JsonValueBoolean json -> Opt.<JsonValue>none();
                                    case JsonValueNull json -> Opt.<JsonValue>none();
                                };
                            case Segment.Index segmentKey ->
                                switch (at) {
                                    case JsonValueArray json ->
                                        segmentKey.index() >= 0 && segmentKey.index() < json.len()
                                                ? Opt.some(json.get(segmentKey.index()))
                                                : Opt.<JsonValue>none();
                                    case JsonValueObject json -> Opt.<JsonValue>none();
                                    case JsonValueString json -> Opt.<JsonValue>none();
                                    case JsonValueNumber json -> Opt.<JsonValue>none();
                                    case JsonValueBoolean json -> Opt.<JsonValue>none();
                                    case JsonValueNull json -> Opt.<JsonValue>none();
                                };
                            case Segment.Slice segmentKey ->
                                switch (at) {
                                    case JsonValueArray json -> {
                                        var end = Math.min(segmentKey.end(), json.len());
                                        var elements = new TList<JsonValue>();
                                        for (int i = Math.min(segmentKey.begin(), end); i < end; i++)
                                            elements.add(json.get(i));
                                        yield Opt.<JsonValue>some(new JsonValueArray(elements));
                                    }
                                    case JsonValueObject json -> Opt.<JsonValue>none();
                                    case JsonValueString json -> Opt.<JsonValue>none();
                                    case JsonValueNumber json -> Opt.<JsonValue>none();
                                    case JsonValueBoolean json -> Opt.<JsonValue>none();
                                    case JsonValueNull json -> Opt.<JsonValue>none();
                                };
                        })
                        .optUnwrapOr(Opt.none());
            }
            var counts = new TMap<Long, Integer>();
            idsCount(root, counts);
            var replaced = new TMap<Long, Integer>();
            if (old.optIsSome()) idsCount(old.optUnwrap(), replaced);
            var next = new long[] {1};
            for (var id : counts.keySet()) next[0] = Math.max(next[0], id + 1);
            var valueCounts = new TMap<Long, Integer>();
            idsCount(value, valueCounts);
            for (var id : valueCounts.keySet()) next[0] = Math.max(next[0], id + 1);
            var taken = new TMap<Long, Integer>();
            for (var id : counts.keySet()) {
                var left = counts.getOpt(id).optUnwrap() - replaced.getOpt(id).optUnwrapOr(0);
                if (left > 0) taken.put(id, left);
            }
            value = idsAssign(value, taken, next);
        }
        if (depth == segments.size()) return Result.ok(value);
        switch (segments.get(depth)) {
            case Segment.Key segment -> {
                switch (root) {
                    case JsonValueObject json -> {
                        if (json.get(segment.key()).optIsNone()) return Result.err("no key `" + segment.key() + "`");
                        switch (replace(json.get(segment.key()).optUnwrap(), segments, depth + 1, value)) {
                            case Result.Err<JsonValue, String> below -> {
                                return below;
                            }
                            case Result.Ok<JsonValue, String> below -> {
                                var entries = new TOrderedMap<String, JsonValue>();
                                for (var k : json.keys()) {
                                    entries.put(
                                            k,
                                            k.equals(segment.key())
                                                    ? below.value()
                                                    : json.get(k).optUnwrap());
                                }
                                return Result.ok(new JsonValueObject(entries));
                            }
                        }
                    }
                    case JsonValueArray json -> {
                        return Result.err("key `" + segment.key() + "` of an array");
                    }
                    case JsonValueString json -> {
                        return Result.err("key `" + segment.key() + "` of a string");
                    }
                    case JsonValueNumber json -> {
                        return Result.err("key `" + segment.key() + "` of a number");
                    }
                    case JsonValueBoolean json -> {
                        return Result.err("key `" + segment.key() + "` of a boolean");
                    }
                    case JsonValueNull json -> {
                        return Result.err("key `" + segment.key() + "` of null");
                    }
                }
            }
            case Segment.Index segment -> {
                switch (root) {
                    case JsonValueArray json -> {
                        if (segment.index() < 0 || segment.index() >= json.len()) {
                            return Result.err("no element " + segment.index());
                        }
                        switch (replace(json.get(segment.index()), segments, depth + 1, value)) {
                            case Result.Err<JsonValue, String> below -> {
                                return below;
                            }
                            case Result.Ok<JsonValue, String> below -> {
                                var elements = new TList<JsonValue>();
                                for (int i = 0; i < json.len(); i++) {
                                    elements.add(i == segment.index() ? below.value() : json.get(i));
                                }
                                return Result.ok(new JsonValueArray(elements));
                            }
                        }
                    }
                    case JsonValueObject json -> {
                        return Result.err("element " + segment.index() + " of an object");
                    }
                    case JsonValueString json -> {
                        return Result.err("element " + segment.index() + " of a string");
                    }
                    case JsonValueNumber json -> {
                        return Result.err("element " + segment.index() + " of a number");
                    }
                    case JsonValueBoolean json -> {
                        return Result.err("element " + segment.index() + " of a boolean");
                    }
                    case JsonValueNull json -> {
                        return Result.err("element " + segment.index() + " of null");
                    }
                }
            }
            case Segment.Slice segment -> {
                TList<JsonValue> inserted;
                switch (value) {
                    case JsonValueArray json -> inserted = json.elements();
                    case JsonValueObject json -> {
                        return Result.err("a slice replaced by an object");
                    }
                    case JsonValueString json -> {
                        return Result.err("a slice replaced by a string");
                    }
                    case JsonValueNumber json -> {
                        return Result.err("a slice replaced by a number");
                    }
                    case JsonValueBoolean json -> {
                        return Result.err("a slice replaced by a boolean");
                    }
                    case JsonValueNull json -> {
                        return Result.err("a slice replaced by null");
                    }
                }
                switch (root) {
                    case JsonValueArray json -> {
                        var end = Math.min(segment.end(), json.len());
                        var begin = Math.min(segment.begin(), end);
                        var elements = new TList<JsonValue>();
                        for (int i = 0; i < begin; i++) elements.add(json.get(i));
                        elements.addAll(inserted);
                        for (int i = end; i < json.len(); i++) elements.add(json.get(i));
                        return Result.ok(new JsonValueArray(elements));
                    }
                    case JsonValueObject json -> {
                        return Result.err("a slice of an object");
                    }
                    case JsonValueString json -> {
                        return Result.err("a slice of a string");
                    }
                    case JsonValueNumber json -> {
                        return Result.err("a slice of a number");
                    }
                    case JsonValueBoolean json -> {
                        return Result.err("a slice of a boolean");
                    }
                    case JsonValueNull json -> {
                        return Result.err("a slice of null");
                    }
                }
            }
        }
    }
}
