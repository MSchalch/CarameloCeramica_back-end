package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "pedido_pagamentos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PagamentoPedido extends EntidadeDominio {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pedido_id", nullable = false)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private Pedido pedido;

    @Column(name = "forma_pagamento", nullable = false, length = 50)
    private String formaPagamento; // 'CARTAO' ou 'CUPOM_TROCA'

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "cartao_id")
    private CartaoCredito cartao;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "cupom_troca_id")
    private Cupom cupomTroca;

    @Column(name = "valor_pago", nullable = false, precision = 10, scale = 2)
    private BigDecimal valorPago;
}
