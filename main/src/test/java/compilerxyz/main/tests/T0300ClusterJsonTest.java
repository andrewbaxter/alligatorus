package compilerxyz.main.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import compilerxyz.main.langhelp.cluster.ClusterJson;
import compilerxyz.main.safejson.JsonValues;
import java.io.IOException;
import org.junit.jupiter.api.Test;

public final class T0300ClusterJsonTest {
    @Test
    public void test03000RoundTripsEveryNodeKind() throws IOException {
        var text =
                "{\"a\":[1,-2,3.5,true,false,null,\"s\u00e9\",{}],\"b\":{\"c\":9007199254740993,\"d\":\"\"},\"e\":[]}";
        var value = JsonValues.parse(text);
        var node = ClusterJson.toNode(value);
        assertEquals(text, node.toString());
        assertEquals(JsonValues.serialize(value), JsonValues.serialize(ClusterJson.fromNode(node)));
    }
}
