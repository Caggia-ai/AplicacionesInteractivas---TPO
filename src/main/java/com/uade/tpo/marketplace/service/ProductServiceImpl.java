package com.uade.tpo.marketplace.service;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import com.uade.tpo.marketplace.entity.Product;
import com.uade.tpo.marketplace.entity.User;
import com.uade.tpo.marketplace.entity.dto.ProductPatchRequest;
import com.uade.tpo.marketplace.entity.Category;
import com.uade.tpo.marketplace.repository.CategoryRepository;
import com.uade.tpo.marketplace.repository.UserRepository;

import com.uade.tpo.marketplace.exceptions.ProductDuplicateException;
import com.uade.tpo.marketplace.repository.ProductRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;


@Service
public class ProductServiceImpl implements ProductService {

    @Autowired
    private com.uade.tpo.marketplace.repository.CartItemRepository cartItemRepository;


    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Override
    public Page<Product> getProducts(Long categoryId, Integer minPrice, Integer maxPrice, String keyword, PageRequest pageable) {
        return productRepository.findWithFilters(categoryId, minPrice, maxPrice, keyword, pageable);
    }

    public Optional<Product> getProductById(Long productId) {
        return productRepository.findByIdAndState(productId, true);
    }

    public Product createProduct(String name, String description, int price, int stock, int discount_percentage, Long id_category, Long id_user) throws ProductDuplicateException {
        Optional<Product> productos = productRepository.findByName(name);
        if (productos.isEmpty()){
            Category category = categoryRepository.findById(id_category).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Categoría no encontrada"));
                
            User user = userRepository.findById(id_user).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
            
            Product product = new Product(name, description, price, stock, discount_percentage);
            
            product.setCategory(category);
            product.setUser(user);
            
            return productRepository.save(product);
        }
        throw new ProductDuplicateException();
    }

    public Product patchProduct(Long id, ProductPatchRequest request, User currentUser) {
        Product product = productRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto no encontrado"));

        // Verificamos que el usuario logueado sea el dueño del producto (o un ADMIN)
        if (!product.getUser().getId_user().equals(currentUser.getId_user()) 
            && !currentUser.getRole().name().equals("ADMIN")) {
            throw new AccessDeniedException("No tienes permiso para modificar este producto");
        }

        if (request.getName() != null) {
            if (request.getName().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del producto no puede estar vacío.");
            }
            product.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            if (request.getDescription().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La descripción del producto no puede estar vacía.");
            }
            product.setDescription(request.getDescription().trim());
        }
        if (request.getPrice() != null) {
            if (request.getPrice() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El precio debe ser mayor a 0.");
            }
            product.setPrice(request.getPrice());
        }
        if (request.getStock() != null) {
            if (request.getStock() < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El stock no puede ser negativo.");
            }
            product.setStock(request.getStock());
        }
        if (request.getDiscount_percentage() != null) {
            if (request.getDiscount_percentage() < 0 || request.getDiscount_percentage() > 99) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El descuento debe estar entre 0 y 99.");
            }
            product.setDiscount_percentage(request.getDiscount_percentage());
        }
        if (request.getState() != null) {
            product.setState(request.getState());
        }

        return productRepository.save(product);
    }

    @Transactional
    public void disableProduct(Long productId, User currentUser) {
        Product product = productRepository.findById(productId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto no encontrado"));

        if (!product.getUser().getId_user().equals(currentUser.getId_user()) 
            && !currentUser.getRole().name().equals("ADMIN")) {
            throw new AccessDeniedException("No tienes permiso para deshabilitar este producto");
        }

        // Eliminamos el producto de cualquier carrito activo para que no queden ítems fantasma
        if (product.getCartItems() != null && !product.getCartItems().isEmpty()) {
            cartItemRepository.deleteAll(product.getCartItems());
        }

        product.setState(false);
        productRepository.save(product);
    }


    @Override
    public java.util.List<Product> getSellerProducts(User currentUser) {
        if (currentUser.getRole().name().equals("ADMIN")) {
            return productRepository.findAll();
        }
        return productRepository.findByUserId(currentUser.getId_user());
    }
}
