# Sample Shop

A tiny Spring Boot online shop used to demo MergeMate.

## Features
- User registration and login (`AuthController`, `AuthService`)
- Price preview with coupons and 18% tax (`CheckoutController`, `PriceCalculator`)
- Placing and cancelling orders (`OrderController`, `OrderService`)
- Stock checks (`InventoryService`), payments (`PaymentService`) and emails (`EmailService`)

## Run
```
mvn spring-boot:run
```
The app starts on port 8081.

## Contributing
1. Create a branch from `main`.
2. Add tests for every change.
3. Open a pull request — MergeMate reviews it automatically.

## Coupons
| Code | Discount |
| --- | --- |
| WELCOME10 | 10% |
| FESTIVE25 | 25% |
