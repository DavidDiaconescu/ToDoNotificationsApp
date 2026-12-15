package com.todo.notificationservice.security;

import com.todo.notificationservice.messaging.TaskNotificationListener;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.security.Principal;

/**
 * Secures the STOMP endpoint:
 * - CONNECT must carry "Authorization: Bearer <jwt>" (browsers cannot set headers on the WebSocket handshake,
 *   so the token travels in the STOMP CONNECT frame instead);
 * - SUBSCRIBE is only allowed to the caller's own /topic/notifications/{userId};
 * - SEND is rejected: clients only listen, only the server publishes notifications.
 * Throwing here makes Spring send a STOMP ERROR frame and close the session.
 */
@Component
@RequiredArgsConstructor
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final String BEARER = "Bearer ";

    private final JwtService jwtService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }
        switch (accessor.getCommand()) {
            case CONNECT -> accessor.setUser(authenticate(accessor.getFirstNativeHeader("Authorization")));
            case SUBSCRIBE -> checkSubscription(accessor.getUser(), accessor.getDestination());
            case SEND -> throw new MessagingException("Clients may not send messages");
            default -> { }
        }
        return message;
    }

    private StompPrincipal authenticate(String header) {
        if (header == null || !header.startsWith(BEARER)) {
            throw new MessagingException("Missing Authorization header");
        }
        try {
            return jwtService.parse(header.substring(BEARER.length()));
        } catch (JwtException | IllegalArgumentException e) {
            throw new MessagingException("Invalid or expired token");
        }
    }

    private void checkSubscription(Principal user, String destination) {
        if (user == null) {
            throw new MessagingException("Not authenticated");
        }
        if (!(TaskNotificationListener.USER_TOPIC_PREFIX + user.getName()).equals(destination)) {
            throw new MessagingException("Forbidden destination: " + destination);
        }
    }
}
