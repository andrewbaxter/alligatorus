package compilerxyz.main.langhelp.cluster;

import compilerxyz.prelude.util.TList;
import java.io.IOException;

public interface ClusterJobContainer {
    ClusterJobContained clusterJobContainerPrepare(long job, long memoryMb, long cores) throws IOException;

    interface ClusterJobContained {
        TList<String> clusterJobContainedJvmOptions();

        TList<String> clusterJobContainedCommand(TList<String> argv);

        void clusterJobContainedStarted(long pid);

        Usage clusterJobContainedUsage();

        boolean clusterJobContainedOutOfMemory(int exitStatus);

        void clusterJobContainedClose();
    }

    record Usage(long peakMb, long cpuMs) {}
}
