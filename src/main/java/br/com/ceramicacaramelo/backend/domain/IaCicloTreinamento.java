package br.com.ceramicacaramelo.backend.domain;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ia_ciclos_treinamento")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IaCicloTreinamento extends EntidadeDominio {

    @Column(name = "versao_modelo", nullable = false, length = 100)
    private String versaoModelo;

    @Column(name = "total_vendas_processadas", nullable = false)
    private Integer totalVendasProcessadas = 0;

    @Column(name = "total_feedbacks_processados", nullable = false)
    private Integer totalFeedbacksProcessados = 0;

    @Column(name = "exemplos_jsonl_gerados", nullable = false)
    private Integer exemplosJsonlGerados = 0;

    @Column(name = "resumo_ajuste", columnDefinition = "TEXT")
    private String resumoAjuste;
}
