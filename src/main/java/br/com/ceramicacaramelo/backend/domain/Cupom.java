package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "cupons")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Cupom extends EntidadeDominio {

    @Column(unique = true, nullable = false, length = 100)
    private String codigo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private TipoCupom tipo;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal valor;

    @Column(nullable = false)
    private Boolean ativo = true;

    @Column(name = "data_validade")
    private LocalDate dataValidade;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cliente_id")
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Cliente cliente;

    public enum TipoCupom {
        PROMOCIONAL,
        TROCA
    }
}
