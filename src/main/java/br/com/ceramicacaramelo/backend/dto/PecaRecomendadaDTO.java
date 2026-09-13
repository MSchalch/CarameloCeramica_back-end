package br.com.ceramicacaramelo.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PecaRecomendadaDTO {
    private Long id;
    private String nome;
    private String categoria;
    private BigDecimal valorVenda;
    private String imagemUrl;
    private String tipoArgila;
    private String tipoEsmalte;
    private Integer estoque;
}
