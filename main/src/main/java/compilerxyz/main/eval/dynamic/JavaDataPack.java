package compilerxyz.main.eval.dynamic;

import compilerxyz.main.langhelp.CacheDamaged;
import compilerxyz.prelude.util.TList;
import java.lang.reflect.Array;
import java.nio.ByteBuffer;

public final class JavaDataPack {
    private JavaDataPack() {}

    public static byte[] pack(JavaDataDescriptor descriptor, TList<Object> values) {
        var buffer = ByteBuffer.allocate(descriptor.packedWidth() * values.size());
        for (var value : values) descriptor.packedPut(buffer, value);
        return buffer.array();
    }

    public static byte[] packArray(JavaDataDescriptor descriptor, Object array) {
        var buffer = ByteBuffer.allocate(descriptor.packedWidth() * Array.getLength(array));
        descriptor.packedPutAll(buffer, array);
        return buffer.array();
    }

    public static TList<Object> unpack(JavaDataDescriptor descriptor, byte[] data) {
        var buffer = ByteBuffer.wrap(data);
        var out = new TList<Object>(packedCount(descriptor, data));
        while (buffer.hasRemaining()) out.add(descriptor.packedGet(buffer));
        return out;
    }

    public static Object unpackArray(JavaDataDescriptor descriptor, byte[] data) {
        return descriptor.packedGetAll(ByteBuffer.wrap(data), packedCount(descriptor, data));
    }

    private static int packedCount(JavaDataDescriptor descriptor, byte[] data) {
        var width = descriptor.packedWidth();
        if (data.length % width != 0) {
            throw new CacheDamaged(
                    "packed " + descriptor + " data: " + data.length + " bytes is not a multiple of " + width);
        }
        return data.length / width;
    }
}
