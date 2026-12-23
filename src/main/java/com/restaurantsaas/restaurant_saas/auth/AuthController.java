package com.restaurantsaas.restaurant_saas.auth;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        return service.login(req);
    }
    @PostMapping("/register-restaurant")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse registerRestaurant(@Valid @RequestBody RegisterRestaurantRequest req) {
        return service.registerRestaurant(req);
    }

    @PostMapping("/register-customer")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse registerCustomer(@Valid @RequestBody RegisterCustomerRequest req) {
        return service.registerCustomer(req);
    }
}