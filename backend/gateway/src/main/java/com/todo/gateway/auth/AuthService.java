package com.todo.gateway.auth;

import com.todo.gateway.security.JwtService;
import com.todo.gateway.user.AppUser;
import com.todo.gateway.user.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    /** Hash compared against when the user does not exist, so both failure paths cost one BCrypt check. */
    private String dummyHash;

    public AuthResponse register(RegisterRequest request) {
        if (users.existsByUsername(request.username())) {
            throw new UsernameTakenException(request.username());
        }
        try {
            AppUser user = users.save(new AppUser(request.username(), passwordEncoder.encode(request.password())));
            return tokenFor(user);
        } catch (DataIntegrityViolationException e) {
            // two concurrent registrations with the same name: the unique constraint decides
            throw new UsernameTakenException(request.username());
        }
    }

    public AuthResponse login(LoginRequest request) {
        Optional<AppUser> user = users.findByUsername(request.username());
        String hash = user.map(AppUser::getPasswordHash).orElseGet(this::dummyHash);
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user.isEmpty() || !matches) {
            // Same exception and message (and the same BCrypt cost) for "unknown user" and "wrong password".
            throw new InvalidCredentialsException();
        }
        return tokenFor(user.get());
    }

    private AuthResponse tokenFor(AppUser user) {
        JwtService.IssuedToken issued = jwtService.issue(user.getId(), user.getUsername());
        return AuthResponse.bearer(issued.token(), issued.expiresInSeconds(),
                new UserResponse(user.getId(), user.getUsername()));
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("dummy-password-for-timing");
        }
        return dummyHash;
    }
}
