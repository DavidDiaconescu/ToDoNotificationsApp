package com.todo.notificationservice.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;

import java.security.Principal;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit tests of the WebSocket (STOMP) security rules, no Spring context and no RabbitMQ needed. */
class StompAuthChannelInterceptorTest {

    private static final String SECRET = "dGVzdC1vbmx5LXNpZ25pbmcta2V5LWZvci1qd3QtdGVzdHMtMDEyMzQ1Njc4OWFi";
    private static final String OTHER_SECRET = "b3RoZXItc2VjcmV0LW9mLWF0LWxlYXN0LTMyLWJ5dGVzLWxvbmctMTIzNDU2Nzg=";

    private final StompAuthChannelInterceptor interceptor = new StompAuthChannelInterceptor(new JwtService(SECRET));

    private static String token(String secret, String userId, Instant expiresAt) {
        return Jwts.builder().subject(userId).claim("username", "u" + userId)
                .issuedAt(Date.from(expiresAt.minusSeconds(3600))).expiration(Date.from(expiresAt))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)), Jwts.SIG.HS256).compact();
    }

    private static String validToken(String userId) {
        return token(SECRET, userId, Instant.now().plusSeconds(3600));
    }

    private static Message<byte[]> frame(StompCommand command, String authorization, String destination, Principal user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        if (authorization != null) accessor.addNativeHeader("Authorization", authorization);
        if (destination != null) accessor.setDestination(destination);
        if (user != null) accessor.setUser(user);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private Principal connect(String authorization) {
        Message<?> result = interceptor.preSend(frame(StompCommand.CONNECT, authorization, null, null), null);
        return StompHeaderAccessor.wrap(result).getUser();
    }

    @Test
    void connectWithValidTokenSetsTheUserFromTheToken() {
        assertThat(connect("Bearer " + validToken("7")).getName()).isEqualTo("7");
    }

    @Test
    void connectWithoutTokenIsRejected() {
        assertThatThrownBy(() -> connect(null)).isInstanceOf(MessagingException.class);
    }

    @Test
    void connectWithTamperedExpiredOrForeignTokenIsRejected() {
        String valid = validToken("7");
        String tampered = valid.substring(0, valid.length() - 1) + (valid.endsWith("A") ? "B" : "A");
        String expired = token(SECRET, "7", Instant.now().minusSeconds(60));
        String foreign = token(OTHER_SECRET, "7", Instant.now().plusSeconds(3600));

        for (String bad : new String[]{tampered, expired, foreign, "not-a-jwt"}) {
            assertThatThrownBy(() -> connect("Bearer " + bad)).isInstanceOf(MessagingException.class);
        }
    }

    @Test
    void subscribeOnlyToOwnTopic() {
        Principal user = connect("Bearer " + validToken("7"));

        interceptor.preSend(frame(StompCommand.SUBSCRIBE, null, "/topic/notifications/7", user), null);
        assertThatThrownBy(() -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/notifications/8", user), null))
                .isInstanceOf(MessagingException.class);
        assertThatThrownBy(() -> interceptor.preSend(
                frame(StompCommand.SUBSCRIBE, null, "/topic/notifications/7", null), null))
                .isInstanceOf(MessagingException.class);
    }

    @Test
    void clientsMayNotSend() {
        Principal user = connect("Bearer " + validToken("7"));
        assertThatThrownBy(() -> interceptor.preSend(
                frame(StompCommand.SEND, null, "/topic/notifications/7", user), null))
                .isInstanceOf(MessagingException.class);
    }
}
