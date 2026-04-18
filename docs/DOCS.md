# Spring Pagination — Documentação

Exemplos práticos das várias formas de paginar com **Spring Boot 4** + **Spring Data JPA** + **PostgreSQL**, usando **Lombok + MapStruct** na camada de DTO.

## Sumário

- [Arquitetura](#arquitetura)
- [Pré-requisitos](#pré-requisitos)
- [Como executar](#como-executar)
- [Visão geral dos endpoints](#visão-geral-dos-endpoints)
- [1. `Page<T>` — offset + COUNT](#1-paget--offset--count)
- [2. `Slice<T>` — offset sem COUNT](#2-slicet--offset-sem-count)
- [3. Keyset / cursor pagination](#3-keyset--cursor-pagination)
- [4. `Window<T>` + `ScrollPosition`](#4-windowt--scrollposition)
- [5. `@Query` com `countQuery` explícito](#5-query-com-countquery-explícito)
- [6. Specifications (filtros dinâmicos)](#6-specifications-filtros-dinâmicos)
- [Envelope de resposta](#envelope-de-resposta)
- [Dicas e boas práticas](#dicas-e-boas-práticas)

---

## Arquitetura

```
spring_pagination/
├── config/        # DataSeeder
├── controller/    # ProductController (HTTP) + ApiExceptionHandler
├── dto/           # ProductResponse + envelopes (PageResponse/SliceResponse/CursorPageResponse/WindowResponse)
├── entity/        # Product (JPA)
├── mapper/        # ProductMapper (MapStruct → ProductResponse)
├── pagination/    # Cursor (encode/decode de cursor opaco em base64) + InvalidCursorException
├── repository/    # ProductRepository + ProductSpecifications
└── service/       # ProductService
```

Fluxo geral:

```
HTTP Request ─▶ Controller ─ extrai Pageable/cursor + filtros
            ─▶ Service    ─ orquestra repository e mapeia via MapStruct
            ─▶ Repository ─ gera SQL (LIMIT/OFFSET, COUNT, keyset, scroll...)
            ─▶ PostgreSQL
```

`Product → ProductResponse` é feito pelo `ProductMapper` (MapStruct + `componentModel = SPRING`), evitando o acoplamento entidade ↔ API.

---

## Pré-requisitos

- Java 25
- Docker + Docker Compose (PostgreSQL)
- Gradle Wrapper incluído

## Como executar

```bash
docker compose up -d
./gradlew bootRun
```

Na primeira execução o `DataSeeder` popula a base com **75 produtos** em 5 categorias (`Books`, `Electronics`, `Clothing`, `Kitchen`, `Toys`), com `createdAt` escalonado em horas decrescentes.

Verifique:

```bash
curl http://localhost:8080/api/products
```

---

## Visão geral dos endpoints

| Método | Endpoint                        | Estratégia                                 |
| ------ | ------------------------------- | ------------------------------------------ |
| GET    | `/api/products`                 | `Page<T>` (offset + COUNT)                 |
| GET    | `/api/products/slice`           | `Slice<T>` (offset sem COUNT)              |
| GET    | `/api/products/keyset`          | Keyset manual com cursor opaco (base64)    |
| GET    | `/api/products/window`          | `Window<T>` + `KeysetScrollPosition` (category opcional) |
| GET    | `/api/products/price-range`     | `@Query` com `countQuery` explícito         |
| GET    | `/api/products/search`          | `Specification` (filtros dinâmicos)        |

Parâmetros de `Pageable` aceitos em todos os endpoints que recebem `Pageable`:

| Parâmetro | Padrão            | Descrição                                   |
| --------- | ----------------- | ------------------------------------------- |
| `page`    | `0`               | Índice da página (0-based)                  |
| `size`    | `10`              | Itens por página                            |
| `sort`    | `createdAt,desc`  | Campo e direção (pode ser repetido)         |

---

## 1. `Page<T>` — offset + COUNT

Uso clássico. O Spring Data executa duas queries: `SELECT ... LIMIT ? OFFSET ?` e `SELECT COUNT(*)`.

**Request**

```bash
curl "http://localhost:8080/api/products?category=Books&page=0&size=5&sort=price,desc"
```

**Repository**

```java
Page<Product> findByCategoryIgnoreCase(String category, Pageable pageable);
Page<Product> findByNameContainingIgnoreCase(String name, Pageable pageable);
```

> O projeto normaliza `category` em novas escritas no `@PrePersist/@PreUpdate` de `Product`, mas as consultas usam `IgnoreCase` para continuar funcionando com dados legados já gravados em outro casing.

**Service**

```java
Page<Product> page = productRepository.findByCategoryIgnoreCase(category, pageable);
return PageResponse.from(page, productMapper::toResponse);
```

**Resposta** — ver [Envelope de resposta](#envelope-de-resposta).

> Prós: sabe o total de páginas. Contras: `COUNT(*)` escala mal em tabelas grandes.

---

## 2. `Slice<T>` — offset sem COUNT

Igual ao `Page` mas sem a query de `COUNT`. Ideal para feeds com "carregar mais" que não precisam mostrar o total.

**Request**

```bash
curl "http://localhost:8080/api/products/slice?category=Books&size=5"
```

**Repository**

```java
Slice<Product> findSliceByCategoryIgnoreCase(String category, Pageable pageable);
```

**Resposta**

```json
{
  "content": [ ... ],
  "page": 0,
  "size": 5,
  "first": true,
  "last": false,
  "hasNext": true
}
```

> Sem `totalElements` / `totalPages`. `hasNext` é derivado buscando `size + 1` linhas por baixo dos panos.

---

## 3. Keyset / cursor pagination

Em vez de `OFFSET`, avança pelo **último valor ordenável** retornado (no projeto: `createdAt` + `id` como desempate). Performa em O(log n) mesmo em tabelas enormes.

**Request (primeira página)**

```bash
curl "http://localhost:8080/api/products/keyset?size=5"
```

**Resposta**

```json
{
  "content": [ ... ],
  "size": 5,
  "hasNext": true,
  "nextCursor": "MjAyNi0wNC0xN1QwODozMjo1My45MzUxMDNafDU"
}
```

**Request (próxima página)** — basta enviar `nextCursor`:

```bash
curl "http://localhost:8080/api/products/keyset?size=5&cursor=MjAyNi0w..."
```

**Repository** — duas queries JPQL distintas para evitar `is null` com tipagem ambígua no PostgreSQL:

```java
@Query("""
        select p from Product p
        order by p.createdAt desc, p.id desc
        """)
List<Product> findFirstPageKeyset(Limit limit);

@Query("""
        select p from Product p
        where p.createdAt < :createdAt
           or (p.createdAt = :createdAt and p.id < :id)
        order by p.createdAt desc, p.id desc
        """)
List<Product> findNextPageKeyset(
        @Param("createdAt") Instant createdAt,
        @Param("id") Long id,
        Limit limit
);
```

O cursor é opaco (base64 de `createdAt|id`) — cliente nunca deve interpretá-lo. Ver `pagination/Cursor.java` (um `record`). `Cursor.decode` retorna `Optional<Cursor>`: vazio para `null`/em branco, exceção `InvalidCursorException` → **HTTP 400** para cursor malformado. `size` é validado em `1..100`. O campo `sort` do `Pageable` é validado contra um whitelist (`SortWhitelist`) — campo desconhecido também devolve 400.

> Prós: consistente sob inserts concorrentes, sem `OFFSET`. Contras: sem "pular para página N" e exige ordem determinística.

---

## 4. `Window<T>` + `ScrollPosition`

API unificada do Spring Data 3+ que abstrai **offset** ou **keyset** por trás da mesma interface.

**Request**

```bash
# primeira janela (sem filtro)
curl "http://localhost:8080/api/products/window?size=5"

# filtrando por categoria
curl "http://localhost:8080/api/products/window?category=Books&size=5"

# próxima janela (envie o cursor retornado)
curl "http://localhost:8080/api/products/window?category=Books&size=5&cursor=MjAyNi0w..."
```

`category` é opcional; `size` aceita 1..100 (padrão 10).

**Repository**

```java
Window<Product> findByCategoryOrderByCreatedAtDescIdDesc(
        String category,
        ScrollPosition position,
        Limit limit
);

Window<Product> findAllByOrderByCreatedAtDescIdDesc(
        ScrollPosition position,
        Limit limit
);
```

**Service**

```java
ScrollPosition position = cursor == null || cursor.isBlank()
        ? ScrollPosition.keyset()
        : ScrollPosition.forward(Map.of(
              "createdAt", decoded.getCreatedAt(),
              "id",        decoded.getId()
          ));
Limit limit = Limit.of(size);

Window<Product> window = (category != null && !category.isBlank())
        ? productRepository.findByCategoryIgnoreCaseOrderByCreatedAtDescIdDesc(category, position, limit)
        : productRepository.findAllByOrderByCreatedAtDescIdDesc(position, limit);
```

> `KeysetScrollPosition` usa os campos da cláusula `ORDER BY` do método derivado. Também existe `ScrollPosition.offset()` se você preferir paginação por índice.

---

## 5. `@Query` com `countQuery` explícito

Quando a query é JPQL/SQL nativo, o Spring precisa saber **exatamente** como contar — derivá-la automaticamente falha para joins/subselects/`distinct`. Declare a `countQuery` separadamente:

**Request**

```bash
curl "http://localhost:8080/api/products/price-range?min=20&max=40&size=5&sort=price,asc"
```

**Repository**

```java
@Query(
        value = """
                select p from Product p
                where p.price between :min and :max
                """,
        countQuery = """
                select count(p) from Product p
                where p.price between :min and :max
                """
)
Page<Product> findByPriceRange(
        @Param("min") BigDecimal min,
        @Param("max") BigDecimal max,
        Pageable pageable
);
```

---

## 6. Specifications (filtros dinâmicos)

Para filtros combináveis (o cliente envia **alguns** dos campos), use `JpaSpecificationExecutor` + `Specification.allOf(...)`:

**Request**

```bash
curl "http://localhost:8080/api/products/search?category=Books&minPrice=20&maxPrice=60&size=10"
```

**Repository**

```java
public interface ProductRepository
        extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> { ... }
```

**Specification**

```java
public static Specification<Product> hasCategory(String category) {
    if (category == null || category.isBlank()) {
        return Specification.unrestricted();
    }
    return (root, query, cb) -> cb.equal(cb.lower(root.get("category")), category.toLowerCase());
}
```

**Service**

```java
Specification<Product> spec = Specification.allOf(
        ProductSpecifications.hasCategory(category),
        ProductSpecifications.nameContains(name),
        ProductSpecifications.priceGreaterThanOrEqual(minPrice),
        ProductSpecifications.priceLessThanOrEqual(maxPrice)
);
Page<Product> page = productRepository.findAll(spec, pageable);
```

> Cada specification retorna `Specification.unrestricted()` quando o filtro está ausente — isso evita o `IllegalArgumentException` de `Specification.allOf(...)` com elementos nulos.

---

## Envelope de resposta

Para isolar a API da representação do Spring Data, cada estratégia tem seu DTO:

**`PageResponse<T>`** (Page)

```json
{
  "content": [ ... ],
  "page": 0,
  "size": 10,
  "totalElements": 75,
  "totalPages": 8,
  "first": true,
  "last": false
}
```

**`SliceResponse<T>`** (Slice) — igual ao acima **sem** `totalElements`/`totalPages`, mais `hasNext`.

**`CursorPageResponse<T>`** / **`WindowResponse<T>`** (keyset e Window)

```json
{
  "content": [ ... ],
  "size": 10,
  "hasNext": true,
  "nextCursor": "MjAyNi0w..."
}
```

Todos os envelopes e o `ProductResponse` são classes **Lombok** (`@Getter/@Setter/@Builder/@NoArgsConstructor/@AllArgsConstructor`). O mapeamento `Product → ProductResponse` é feito pelo `ProductMapper` (MapStruct). A integração Lombok ↔ MapStruct precisa do annotation processor `lombok-mapstruct-binding` no `build.gradle.kts`.

---

## Dicas e boas práticas

- **Ordene sempre.** Sem `sort`, o banco não garante ordem estável entre páginas. `@PageableDefault(sort = "createdAt", direction = DESC)` já cobre isso.
- **Desempate por PK.** Em keyset/Window, use `ORDER BY <campo>, id` — dois registros com o mesmo `createdAt` sem o `id` causariam saltos/duplicatas.
- **Cuidado com `COUNT(*)`.** Em tabelas grandes a query de contagem fica cara. Prefira `Slice<T>`, keyset, ou `Window<T>`.
- **Limite `size`.** Em produção, configure `spring.data.web.pageable.max-page-size` para evitar páginas gigantes.
- **Índices.** Filtros (`category`, `name`, `price`) e a ordenação do keyset (`createdAt, id`) se beneficiam de índices dedicados.
- **`open-in-view: false`** já está configurado — obriga o service a carregar tudo dentro da transação, evitando `LazyInitializationException`.
- **Cursor opaco.** Nunca prometa ao cliente o formato do cursor; base64 deixa claro que é implementação interna.
- **Normalize antes de indexar.** `category` é salva em lowercase no `@PrePersist` → o índice `idx_products_category` é usado por `findByCategory`. `lower(column) = ?` desabilitaria o índice.
- **Valide o `sort`.** Spring Data repassa qualquer `sort=<prop>` direto para o SQL. Sem whitelist (`SortWhitelist.PRODUCT_FIELDS`), o usuário quebra a query ou expõe colunas não previstas.
- **Credenciais via env var.** O `application.yaml` usa `${SPRING_DATASOURCE_*:fallback}` — dev roda com o default, produção sobrescreve.
