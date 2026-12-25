package compilerxyz.main.langhelp.cluster;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import compilerxyz.main.safejson.JsonValue;
import compilerxyz.main.safejson.JsonValueArray;
import compilerxyz.main.safejson.JsonValueBoolean;
import compilerxyz.main.safejson.JsonValueNull;
import compilerxyz.main.safejson.JsonValueNumberFloat;
import compilerxyz.main.safejson.JsonValueNumberInt;
import compilerxyz.main.safejson.JsonValueObject;
import compilerxyz.main.safejson.JsonValueString;
import compilerxyz.prelude.util.TList;
import compilerxyz.prelude.util.TOrderedMap;

public final class ClusterJson {
    private ClusterJson() {}

    public static JsonNode toNode(JsonValue value) {
        var nodes = JsonNodeFactory.instance;
        return switch (value) {
            case JsonValueNull valueVariant -> nodes.nullNode();
            case JsonValueBoolean valueVariant -> nodes.booleanNode(valueVariant.value());
            case JsonValueNumberInt valueVariant -> nodes.numberNode(valueVariant.value());
            case JsonValueNumberFloat valueVariant -> nodes.numberNode(valueVariant.value());
            case JsonValueString valueVariant -> nodes.textNode(valueVariant.value());
            case JsonValueArray valueVariant -> {
                ArrayNode out = nodes.arrayNode(valueVariant.len());
                for (var element : valueVariant.elements()) out.add(toNode(element));
                yield out;
            }
            case JsonValueObject valueVariant -> {
                ObjectNode out = nodes.objectNode();
                for (var key : valueVariant.keys())
                    out.set(key, toNode(valueVariant.get(key).optUnwrap()));
                yield out;
            }
        };
    }

    public static JsonValue fromNode(JsonNode node) {
        if (node.isNull()) return new JsonValueNull();
        if (node.isBoolean()) return new JsonValueBoolean(node.booleanValue());
        if (node.isIntegralNumber()) return new JsonValueNumberInt(node.longValue());
        if (node.isNumber()) return new JsonValueNumberFloat(node.doubleValue());
        if (node.isTextual()) return new JsonValueString(node.textValue());
        if (node.isArray()) {
            var out = new TList<JsonValue>(node.size());
            for (var element : node) out.add(fromNode(element));
            return new JsonValueArray(out);
        }
        if (node.isObject()) {
            var out = new TOrderedMap<String, JsonValue>();
            for (var entry : node.properties()) out.put(entry.getKey(), fromNode(entry.getValue()));
            return new JsonValueObject(out);
        }
        throw new IllegalStateException("unexpected JSON node " + node.getNodeType());
    }
}
