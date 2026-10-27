package ru.mihozhereb.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpoint;
import ru.mihozhereb.service.EntityChange;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Dependent
@ServerEndpoint("/ws/updates")
public class UpdatesEndpoint {
    private static final Set<Session> SESSIONS = ConcurrentHashMap.newKeySet();
    private static final ObjectMapper JSON = new ObjectMapper();

    @OnOpen
    public void open(Session session) {
        SESSIONS.add(session);
    }

    @OnClose
    public void close(Session session) {
        SESSIONS.remove(session);
    }

    @OnError
    public void error(Session session, Throwable error) {
        SESSIONS.remove(session);
    }

    static void broadcast(@Observes(during = TransactionPhase.AFTER_SUCCESS) EntityChange change)
            throws JsonProcessingException {
        String message = JSON.writeValueAsString(change);
        for (Session session : SESSIONS) {
            synchronized (session) {
                try {
                    session.getBasicRemote().sendText(message);
                } catch (IOException | IllegalStateException e) {
                    SESSIONS.remove(session);
                }
            }
        }
    }
}
