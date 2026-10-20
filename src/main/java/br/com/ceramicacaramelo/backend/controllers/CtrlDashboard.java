package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.dto.DashboardDTO;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api/dashboard")
public class CtrlDashboard {

    @Autowired
    private EntityManager entityManager;

    @GetMapping("/analise")
    public ResponseEntity<DashboardDTO> obterAnalise(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) List<String> categorias) {

        // Período padrão: últimos 30 dias até hoje caso não informados
        LocalDate fim = dataFim != null ? dataFim : LocalDate.now();
        LocalDate inicio = dataInicio != null ? dataInicio : fim.minusDays(30);

        LocalDateTime inicioDateTime = inicio.atStartOfDay();
        LocalDateTime fimDateTime = fim.atTime(23, 59, 59);

        // 1. Resumo Geral
        // RN0074: Somente compras APROVADA, EM TRANSPORTE ou ENTREGUE contam. REPROVADAS/Canceladas são ignoradas.
        TypedQuery<BigDecimal> queryVendas = entityManager.createQuery(
            "SELECT COALESCE(SUM(p.valorTotal), 0) FROM Pedido p WHERE p.status IN ('APROVADA', 'EM TRANSPORTE', 'ENTREGUE', 'PAGAMENTO APROVADO', 'EM TRÂNSITO') AND p.dataPedido BETWEEN :ini AND :fim",
            BigDecimal.class
        );
        queryVendas.setParameter("ini", inicioDateTime);
        queryVendas.setParameter("fim", fimDateTime);
        BigDecimal vendasTotais = queryVendas.getSingleResult();

        // Total de pedidos válidos no período (RN0074)
        TypedQuery<Long> queryPedidos = entityManager.createQuery(
            "SELECT COUNT(p) FROM Pedido p WHERE p.status IN ('APROVADA', 'EM TRANSPORTE', 'ENTREGUE', 'PAGAMENTO APROVADO', 'EM TRÂNSITO') AND p.dataPedido BETWEEN :ini AND :fim",
            Long.class
        );
        queryPedidos.setParameter("ini", inicioDateTime);
        queryPedidos.setParameter("fim", fimDateTime);
        Long pedidosTotais = queryPedidos.getSingleResult();

        // Total de clientes cadastrados
        TypedQuery<Long> queryClientes = entityManager.createQuery(
            "SELECT COUNT(c) FROM Cliente c",
            Long.class
        );
        Long novosClientes = queryClientes.getSingleResult();

        // Trocas solicitadas
        TypedQuery<Long> queryTrocas = entityManager.createQuery(
            "SELECT COUNT(p) FROM Pedido p WHERE p.status IN ('EM TROCA', 'TROCA AUTORIZADA', 'TROCADO', 'TROCA SOLICITADA', 'TROCA ACEITA', 'TROCA PROCESSADA')",
            Long.class
        );
        Long trocasSolicitadas = queryTrocas.getSingleResult();

        // 2. Categorias disponíveis no sistema
        List<String> categoriasDisponiveis = entityManager.createQuery(
            "SELECT DISTINCT p.categoria FROM Peca p WHERE p.categoria IS NOT NULL ORDER BY p.categoria",
            String.class
        ).getResultList();

        if (categoriasDisponiveis.isEmpty()) {
            categoriasDisponiveis = List.of("Bowls", "Pratos", "Xícaras", "Vasos");
        }

        // Categorias a considerar no gráfico
        List<String> categoriasFiltradas = (categorias != null && !categorias.isEmpty())
            ? categorias
            : categoriasDisponiveis;

        // 3. Montar dados para o gráfico de linhas com uma linha para cada categoria (RN0071, RN0073, RN0074, RNF0043)
        // Buscar itens de pedidos aprovados/em transporte/entregues realizados no período
        String jpql = "SELECT DATE(p.dataPedido), i.peca.categoria, SUM(i.valorTotal) " +
                      "FROM Pedido p JOIN p.itens i " +
                      "WHERE p.status IN ('APROVADA', 'EM TRANSPORTE', 'ENTREGUE', 'PAGAMENTO APROVADO', 'EM TRÂNSITO') " +
                      "AND p.dataPedido BETWEEN :ini AND :fim " +
                      "GROUP BY DATE(p.dataPedido), i.peca.categoria " +
                      "ORDER BY DATE(p.dataPedido) ASC";

        List<Object[]> resultados = entityManager.createQuery(jpql, Object[].class)
            .setParameter("ini", inicioDateTime)
            .setParameter("fim", fimDateTime)
            .getResultList();

        long diasPeriodo = java.time.temporal.ChronoUnit.DAYS.between(inicio, fim);
        boolean agruparPorMes = diasPeriodo > 45;
        List<Map<String, Object>> dadosGraficoLinhas = new ArrayList<>();

        if (agruparPorMes) {
            // RN0071 e RN0073: Agrupamento mensal (MM/yyyy) registrando R$ 0,00 para categorias sem venda no mês
            Map<java.time.YearMonth, Map<String, BigDecimal>> mapaMensal = new TreeMap<>();
            DateTimeFormatter fmtMes = DateTimeFormatter.ofPattern("MM/yyyy");

            java.time.YearMonth ymCurr = java.time.YearMonth.from(inicio);
            java.time.YearMonth ymFim = java.time.YearMonth.from(fim);
            while (!ymCurr.isAfter(ymFim)) {
                Map<String, BigDecimal> catsMap = new HashMap<>();
                for (String cat : categoriasFiltradas) {
                    catsMap.put(cat, BigDecimal.ZERO);
                }
                mapaMensal.put(ymCurr, catsMap);
                ymCurr = ymCurr.plusMonths(1);
            }

            for (Object[] row : resultados) {
                LocalDate rowDate;
                if (row[0] instanceof LocalDate ld) {
                    rowDate = ld;
                } else if (row[0] instanceof java.sql.Date sd) {
                    rowDate = sd.toLocalDate();
                } else if (row[0] != null) {
                    rowDate = LocalDate.parse(row[0].toString().substring(0, 10));
                } else {
                    continue;
                }

                String cat = (String) row[1];
                BigDecimal valor = BigDecimal.ZERO;
                if (row[2] instanceof BigDecimal bd) {
                    valor = bd;
                } else if (row[2] instanceof Number num) {
                    valor = BigDecimal.valueOf(num.doubleValue());
                }

                java.time.YearMonth ym = java.time.YearMonth.from(rowDate);
                if (mapaMensal.containsKey(ym) && categoriasFiltradas.contains(cat)) {
                    BigDecimal atual = mapaMensal.get(ym).getOrDefault(cat, BigDecimal.ZERO);
                    mapaMensal.get(ym).put(cat, atual.add(valor));
                }
            }

            for (Map.Entry<java.time.YearMonth, Map<String, BigDecimal>> entry : mapaMensal.entrySet()) {
                Map<String, Object> ponto = new LinkedHashMap<>();
                ponto.put("data", entry.getKey().format(fmtMes));
                entry.getValue().forEach((cat, val) -> ponto.put(cat, val.doubleValue()));
                dadosGraficoLinhas.add(ponto);
            }
        } else {
            // Mapa temporário: LocalDate -> (categoria -> total) garantindo ordem cronológica e linha contínua (RN0073)
            Map<LocalDate, Map<String, BigDecimal>> mapaAgrupado = new TreeMap<>();
            DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd/MM");

            LocalDate curr = inicio;
            while (!curr.isAfter(fim)) {
                Map<String, BigDecimal> catsMap = new HashMap<>();
                for (String cat : categoriasFiltradas) {
                    catsMap.put(cat, BigDecimal.ZERO);
                }
                mapaAgrupado.put(curr, catsMap);
                curr = curr.plusDays(1);
            }

            for (Object[] row : resultados) {
                LocalDate rowDate;
                if (row[0] instanceof LocalDate ld) {
                    rowDate = ld;
                } else if (row[0] instanceof java.sql.Date sd) {
                    rowDate = sd.toLocalDate();
                } else if (row[0] != null) {
                    rowDate = LocalDate.parse(row[0].toString().substring(0, 10));
                } else {
                    continue;
                }

                String cat = (String) row[1];
                BigDecimal valor = BigDecimal.ZERO;
                if (row[2] instanceof BigDecimal bd) {
                    valor = bd;
                } else if (row[2] instanceof Number num) {
                    valor = BigDecimal.valueOf(num.doubleValue());
                }

                if (mapaAgrupado.containsKey(rowDate) && categoriasFiltradas.contains(cat)) {
                    mapaAgrupado.get(rowDate).put(cat, valor);
                }
            }

            for (Map.Entry<LocalDate, Map<String, BigDecimal>> entry : mapaAgrupado.entrySet()) {
                Map<String, Object> ponto = new LinkedHashMap<>();
                ponto.put("data", entry.getKey().format(dtf));
                entry.getValue().forEach((cat, val) -> ponto.put(cat, val.doubleValue()));
                dadosGraficoLinhas.add(ponto);
            }
        }

        DashboardDTO dto = new DashboardDTO(
            vendasTotais,
            pedidosTotais,
            novosClientes,
            trocasSolicitadas,
            categoriasDisponiveis,
            dadosGraficoLinhas
        );

        return ResponseEntity.ok(dto);
    }
}
