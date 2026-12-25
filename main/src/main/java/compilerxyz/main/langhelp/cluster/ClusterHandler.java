package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.Response;

public interface ClusterHandler {
    Response clusterHandlerRequest(Request request);

    void clusterHandlerEvent(Event event);

    void clusterHandlerClosed();
}
