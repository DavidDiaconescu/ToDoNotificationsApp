package com.todo.gateway.auth;

import com.todo.gateway.security.JwtService;
import com.todo.gateway.user.AppUser;
import com.todo.gateway.user.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AppUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public UserResponse register(RegisterRequest request) {
        if (users.existsByUsername(request.username())) {
            throw new UsernameTakenException(request.username());
        }
        try {
            AppUser user = users.save(new AppUser(request.username(), passwordEncoder.encode(request.password())));
            return new UserResponse(user.getId(), user.getUsername());
        } catch (DataIntegrityViolationException e) {
            // two concurrent registrations with the same name: the unique constraint decides
            throw new UsernameTakenException(request.username());
        }
    }

    public AuthResponse login(LoginRequest request) {
        AppUser user = users.findByUsername(request.username())
                .filter(u -> passwordEncoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(InvalidCredentialsException::new);
        return new AuthResponse(jwtService.generateToken(user.getId(), user.getUsername()), user.getId(), user.getUsername());
    }
}
