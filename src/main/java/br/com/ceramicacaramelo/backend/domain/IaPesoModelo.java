package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ia_pesos_modelo")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IaPesoModelo extends EntidadeDominio {

    @Column(name = "cliente_id")
    private Long clienteId;

    @Column(name = "categoria_nome", nullable = false, length = 150)
    private String categoriaNome;

    @Column(name = "peso_vendas", nullable = false)
    private Double pesoVendas = 1.0;

    @Column(name = "peso_feedback", nullable = false)
    private Double pesoFeedback = 0.0;

    @Column(name = "score_final", nullable = false)
    private Double scoreFinal = 1.0;

    @Column(name = "total_vendas_contabilizadas", nullable = false)
    private Integer totalVendasContabilizadas = 0;

    @Column(name = "feedbacks_positivos", nullable = false)
    private Integer feedbacksPositivos = 0;

    @Column(name = "feedbacks_negativos", nullable = false)
    private Integer feedbacksNegativos = 0;
}
