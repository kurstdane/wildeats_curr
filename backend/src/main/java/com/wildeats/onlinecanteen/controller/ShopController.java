package com.wildeats.onlinecanteen.controller;

import java.util.*;
//import java.util.stream.Collectors;

import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
//import org.springframework.web.multipart.MultipartFile;

import com.wildeats.onlinecanteen.dto.ShopResponse;
import com.wildeats.onlinecanteen.dto.CreateShopRequest;
import com.wildeats.onlinecanteen.entity.ShopEntity;
import com.wildeats.onlinecanteen.entity.UserEntity;
import com.wildeats.onlinecanteen.service.ShopService;
import com.wildeats.onlinecanteen.service.UserService;
import com.wildeats.onlinecanteen.service.NotificationService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RestController
@RequestMapping("/api/shops")
@CrossOrigin(origins = { "http://localhost:3000", "http://127.0.0.1:3000" })
public class ShopController {

    private static final Logger logger = LoggerFactory.getLogger(ShopController.class);

    @Autowired
    private ShopService shopService;

    @Autowired
    private UserService userService;

    @Autowired
    private NotificationService notificationService;

    /** Handle validation errors globally */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errors);
    }

    /** Extract userId from JWT */
    private Long getCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getPrincipal() instanceof Long)
                ? (Long) auth.getPrincipal()
                : null;
    }

    /* ===============================
          PUBLIC SHOP ENDPOINTS
       =============================== */

    @GetMapping
    public ResponseEntity<?> getAllShops() {
        List<ShopEntity> shops = shopService.getAllOperationalShops();
        return ResponseEntity.ok(shops.stream().map(ShopResponse::new).toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getShopById(@PathVariable Long id) {
        ShopEntity shop = shopService.getShopById(id);

        if (shop == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Shop not found"));

        if (shop.getStatus() != ShopEntity.Status.ACTIVE)
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Shop is not active"));

        return ResponseEntity.ok(new ShopResponse(shop));
    }

    /* ===============================
              CREATE SHOP
       =============================== */

    @PostMapping
    public ResponseEntity<?> createShop(@Valid @RequestBody CreateShopRequest request) {

        Long userId = getCurrentUserId();
        if (userId == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();

        UserEntity user = userService.getUserById(userId);

        ShopEntity shop = new ShopEntity();
        shop.setShopName(request.getShopName());
        shop.setShopDescr(request.getShopDescr());
        shop.setShopAddress(request.getShopAddress());
        shop.setContactNumber(request.getContactNumber());
        shop.setStatus(ShopEntity.Status.PENDING);
        shop.setIsOpen(false);
        shop.setOwner(user);

        ShopEntity saved = shopService.createShop(shop);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ShopResponse(saved));
    }

    /* ===============================
              ADMIN ROUTES
       =============================== */

    @GetMapping("/admin/all")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getAllShopsAdmin() {
        List<ShopEntity> shops = shopService.getAllShops();
        return ResponseEntity.ok(shops.stream().map(ShopResponse::new).toList());
    }

    /** APPROVE SHOP */
    @PutMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> approveShop(@PathVariable Long id) {

        ShopEntity shop = shopService.getShopById(id);
        if (shop == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Shop not found"));

        ShopEntity approved = shopService.approveShop(id);

        // grant seller role
        UserEntity owner = approved.getOwner();
        if (!owner.isSeller()) {
            userService.addRoleToUser(owner.getUserId(), "SELLER");
        }

        // send notification
        notificationService.createNotification(
            owner.getUserId(),
            "Your shop '" + approved.getShopName() + "' has been APPROVED!"
        );

        return ResponseEntity.ok(new ShopResponse(approved));
    }

    /** REJECT SHOP */
    @PutMapping("/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> rejectShop(@PathVariable Long id) {

        ShopEntity shop = shopService.getShopById(id);
        if (shop == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Shop not found"));

        ShopEntity rejected = shopService.rejectShop(id);

        notificationService.createNotification(
            rejected.getOwner().getUserId(),
            "Your shop '" + rejected.getShopName() + "' was REJECTED by the admin."
        );

        return ResponseEntity.ok(new ShopResponse(rejected));
    }

}
