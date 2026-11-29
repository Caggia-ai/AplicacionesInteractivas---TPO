package com.uade.tpo.marketplace.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

import com.uade.tpo.marketplace.entity.User;
import com.uade.tpo.marketplace.entity.Cart;
import com.uade.tpo.marketplace.entity.CartItem;
import com.uade.tpo.marketplace.entity.Product;
import com.uade.tpo.marketplace.repository.CartItemRepository;
import com.uade.tpo.marketplace.repository.CartRepository;
import com.uade.tpo.marketplace.repository.ProductRepository;

@Service
public class CartItemServiceImpl implements CartItemService {
    @Autowired private CartItemRepository cartItemRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private ProductRepository productRepository;

    @Transactional
    public Cart addItemToCart(Long targetUserId, Long productId, int quantityToAdd, User currentUser) {
        if (!targetUserId.equals(currentUser.getId_user()) && !currentUser.getRole().name().equals("ADMIN")) {
            throw new AccessDeniedException("No tienes permisos para modificar este carrito");
        }
        
        if (quantityToAdd <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad a agregar debe ser mayor a cero.");
        }

        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto no encontrado"));
        if (!product.isState()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El producto ya no está disponible.");
        }
        Cart cart = cartRepository.findByUserId(targetUserId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "El usuario no tiene carrito"));

        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId_cart(), productId)
            .orElseGet(() -> {
                CartItem newItem = new CartItem();
                newItem.setCart(cart);
                newItem.setProduct(product);
                newItem.setQuantity(0);
                return newItem; // Ya no seteamos unit_price aquí
            });

        int newQuantity = item.getQuantity() + quantityToAdd;
        
        if (newQuantity > product.getStock()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No hay suficiente stock de " + product.getName()
                + " (disponible: " + product.getStock() + ").");
        }

        item.setQuantity(newQuantity);
        cartItemRepository.save(item);

        // Ya no actualizamos el total del Cart, solo retornamos el carrito
        return cart; 
}

    @Transactional
    public Optional<CartItem> removeItemFromCart(Long targetUserId, Long productId, User currentUser) {
        if (!targetUserId.equals(currentUser.getId_user()) && !currentUser.getRole().name().equals("ADMIN")) {
            throw new AccessDeniedException("No tienes permisos para modificar este carrito");
        }
        
        Cart cart = cartRepository.findByUserId(targetUserId)
            .orElseThrow(() -> new RuntimeException("Error crítico: el usuario no tiene carrito asignado"));
        
        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId_cart(), productId)
            .orElseThrow(() -> new RuntimeException("Error crítico: el producto no está en el carrito"));
            
        item.setQuantity(item.getQuantity() - 1); 

        if (item.getQuantity() <= 0) {
            cartItemRepository.delete(item); 
            return Optional.empty(); 
        } 
        
        cartItemRepository.save(item);
        return Optional.of(item);
    }
    
    @Transactional
    public void removeProductEntirely(Long targetUserId, Long productId, User currentUser) {
        if (!targetUserId.equals(currentUser.getId_user()) && !currentUser.getRole().name().equals("ADMIN")) {
            throw new AccessDeniedException("No tienes permisos para modificar este carrito");
        }
        Cart cart = cartRepository.findByUserId(targetUserId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "El usuario no tiene carrito asignado"));
            
        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId_cart(), productId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "El producto no está en el carrito"));

        cartItemRepository.delete(item);
    }

    @Transactional
    public CartItem setItemQuantity(Long targetUserId, Long productId, int exactQuantity, User currentUser) {
        if (!targetUserId.equals(currentUser.getId_user()) && !currentUser.getRole().name().equals("ADMIN")) {
            throw new AccessDeniedException("No tienes permisos para modificar este carrito");
        }
        
        // Si mandan cantidad 0 o menos, lo eliminamos directamente
        if (exactQuantity <= 0) {
            removeProductEntirely(targetUserId, productId, currentUser);
            return null;
        }

        Cart cart = cartRepository.findByUserId(targetUserId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "El usuario no tiene carrito"));
            
        CartItem item = cartItemRepository.findByCartIdAndProductId(cart.getId_cart(), productId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "El producto no está en el carrito"));

        Product product = item.getProduct();
        if (exactQuantity > product.getStock()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No hay suficiente stock (disponible: " + product.getStock() + ").");
        }

        item.setQuantity(exactQuantity);
        return cartItemRepository.save(item);
    }
}
