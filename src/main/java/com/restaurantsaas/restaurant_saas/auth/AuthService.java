package com.restaurantsaas.restaurant_saas.auth;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;

@Service
public class AuthService {

    private final AuthRepository repo;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final String dummyHash;

    public AuthService(AuthRepository repo, PasswordEncoder encoder, TokenService tokens) {
        this.repo = repo;
        this.encoder = encoder;
        this.tokens = tokens;
        this.dummyHash = encoder.encode("not-a-real-password");
    }

    public LoginResponse login(LoginRequest req) {
        String slug = req.tenantSlug().trim().toLowerCase();
        String email = req.email().trim().toLowerCase();
        Optional<LoginUser> found = repo.findUserForLogin(slug, email);

        // Always run one BCrypt check, so "unknown user" and "wrong password"
        // take about the same time and cannot be told apart
        String hashToCheck = found.map(LoginUser::passwordHash).orElse(dummyHash);
        boolean passwordOk = encoder.matches(req.password(), hashToCheck);

        if (found.isEmpty() || !passwordOk) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }
        LoginUser user = found.get();
        return new LoginResponse(tokens.issue(user), "Bearer", tokens.expirySeconds(),
                user.tenantId(), user.role());
    }

    // Tenant and first admin are created together: both succeed or neither does
    @Transactional
    public RegistrationResponse registerRestaurant(RegisterRestaurantRequest req) {
        String name = req.restaurantName().trim();
        String slug = slugify(name);
        if (slug.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Restaurant name needs letters or digits");
        }
        if (repo.tenantSlugExists(slug)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Restaurant already registered");
        }
        String email = req.email().trim().toLowerCase();
        try {
            Long tenantId = repo.createTenant(name, slug);
            Long userId = repo.createUser(tenantId, email,
                    encoder.encode(req.password()), "RESTAURANT_ADMIN");
            return new RegistrationResponse(tenantId, slug, userId, email, "RESTAURANT_ADMIN");
        } catch (DuplicateKeyException e) {
            // two registrations racing for the same name
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Restaurant already registered");
        }
    }

    @Transactional
    public RegistrationResponse registerCustomer(RegisterCustomerRequest req) {
        String slug = req.tenantSlug().trim().toLowerCase();
        Long tenantId = repo.findTenantIdBySlug(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        String email = req.email().trim().toLowerCase();
        if (repo.emailExists(tenantId, email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        try {
            Long userId = repo.createUser(tenantId, email,
                    encoder.encode(req.password()), "CUSTOMER");
            return new RegistrationResponse(tenantId, slug, userId, email, "CUSTOMER");
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
    }

    private String slugify(String name) {
        return name.toLowerCase()
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }
}