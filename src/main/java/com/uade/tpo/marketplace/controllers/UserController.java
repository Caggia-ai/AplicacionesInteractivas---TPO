package com.uade.tpo.marketplace.controllers;

import java.net.URI;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import com.uade.tpo.marketplace.entity.User;
import com.uade.tpo.marketplace.entity.dto.UserResponse;
import com.uade.tpo.marketplace.entity.dto.UserPatchRequest;
import com.uade.tpo.marketplace.entity.dto.UserPatchResponse;
import com.uade.tpo.marketplace.exceptions.UserDuplicateException;
import com.uade.tpo.marketplace.service.UserService;
import com.uade.tpo.marketplace.controllers.config.JwtService;
import org.springframework.web.bind.annotation.CrossOrigin;


@CrossOrigin(origins = "http://localhost:5173")
@RestController
@RequestMapping("users")
public class UserController {

    @Autowired
    private UserService userService;

    @Autowired
    private JwtService jwtService;

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getMyProfile(@AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(UserResponse.fromEntity(currentUser));
    }

    @GetMapping
    public ResponseEntity<Page<UserResponse>> getUsers(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        
        PageRequest pageRequest = (page == null || size == null) 
            ? PageRequest.of(0, Integer.MAX_VALUE) 
            : PageRequest.of(page, size);
            
        Page<UserResponse> userPage = userService.getUsers(pageRequest)
                                                 .map(UserResponse::fromEntity);
        return ResponseEntity.ok(userPage);
    }

    @GetMapping("/{userId}")
    public ResponseEntity<UserResponse> getUserById(@PathVariable Long userId) {
        Optional<User> result = userService.getUserById(userId);
        
        return result.map(user -> ResponseEntity.ok(UserResponse.fromEntity(user)))
                     .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PatchMapping("/{userId}") // Mantenemos el ID para permitir el trabajo del ADMIN
    public ResponseEntity<UserPatchResponse> patchUser(
            @PathVariable Long userId, 
            @RequestBody UserPatchRequest request,
            @AuthenticationPrincipal User currentUser) throws UserDuplicateException {
        
        // El controlador ignora la lógica de seguridad y delega ciegamente.
        // Si el currentUser intenta editar un userId distinto y no es ADMIN,
        // el servicio lanzará el AccessDeniedException.
        User result = userService.patchUser(userId, request, currentUser);
        // Generamos un token nuevo con los datos actualizados ya que, si el patch
        // cambió el email (el "subject" del JWT), el token viejo del cliente
        // quedaría inválido/desincronizado si no le damos uno nuevo en este punto.
        String newToken = jwtService.generateToken(result);
        return ResponseEntity.ok(new UserPatchResponse(UserResponse.fromEntity(result), newToken));
    }
}

