package com.santos.spring_pagination.mapper;

import com.santos.spring_pagination.dto.ProductResponse;
import com.santos.spring_pagination.entity.Product;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

import java.util.List;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface ProductMapper {

    ProductResponse toResponse(Product product);

    List<ProductResponse> toResponseList(List<Product> products);
}
