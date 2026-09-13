package br.com.ceramicacaramelo.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DashboardDTO {
    private BigDecimal vendasTotais;
    private Long pedidosTotais;
    private Long novosClientes;
    private Long trocasSolicitadas;
    private List<String> categoriasDisponiveis;
    // Lista de pontos no tempo para o gráfico: [{ "data": "13/09/2026", "Bowls": 78.00, "Pratos": 0.00, ... }]
    private List<Map<String, Object>> dadosGraficoLinhas;
}
