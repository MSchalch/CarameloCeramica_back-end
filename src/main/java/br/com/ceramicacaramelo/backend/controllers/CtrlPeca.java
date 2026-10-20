package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.domain.Peca;
import br.com.ceramicacaramelo.backend.facade.IFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/pecas")
public class CtrlPeca {

    @Autowired
    private IFacade fachada;

    @PostMapping
    public ResponseEntity<String> salvar(@RequestBody Peca peca) {
        String erro = fachada.salvar(peca);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Peça de cerâmica cadastrada com sucesso");
    }

    @PutMapping
    public ResponseEntity<String> alterar(@RequestBody Peca peca) {
        String erro = fachada.alterar(peca);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Peça de cerâmica atualizada com sucesso");
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> excluir(@PathVariable Long id) {
        Peca peca = new Peca();
        peca.setId(id);
        String erro = fachada.deletar(peca);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Peça de cerâmica excluída com sucesso");
    }

    @GetMapping
    public ResponseEntity<?> consultar(@RequestParam(required = false) String termo,
                                       @RequestParam(required = false) String categoria,
                                       @RequestParam(required = false) String tipoArgila,
                                       @RequestParam(required = false) String tipoEsmalte,
                                       @RequestParam(required = false) String grupoPrecificacao,
                                       @RequestParam(required = false) Boolean vaiAoForno,
                                       @RequestParam(required = false) Boolean vaiAoMicroondas,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        Peca pecaFiltro = new Peca();
        // Resetar defaults booleanos no filtro para não restringir quando não informados (RF0015)
        pecaFiltro.setVaiAoForno(vaiAoForno);
        pecaFiltro.setVaiAoMicroondas(vaiAoMicroondas);

        if (termo != null && !termo.trim().isEmpty()) {
            pecaFiltro.setNome(termo);
        }
        if (categoria != null && !categoria.trim().isEmpty() && !categoria.equalsIgnoreCase("all")) {
            pecaFiltro.setCategoria(categoria);
        }
        if (tipoArgila != null && !tipoArgila.trim().isEmpty()) {
            pecaFiltro.setTipoArgila(tipoArgila);
        }
        if (tipoEsmalte != null && !tipoEsmalte.trim().isEmpty()) {
            pecaFiltro.setTipoEsmalte(tipoEsmalte);
        }
        if (grupoPrecificacao != null && !grupoPrecificacao.trim().isEmpty()) {
            pecaFiltro.setGrupoPrecificacao(grupoPrecificacao);
        }
        return ResponseEntity.ok(fachada.consultarPaginado(pecaFiltro, page, size));
    }

    // RF0051, RN0050, RN0051, RN0061, RN0062, RN0064: Entrada em estoque de peça previamente cadastrada
    @PostMapping("/{id}/entrada-estoque")
    public ResponseEntity<String> registrarEntradaEstoque(@PathVariable Long id, @RequestBody Peca dadosEntrada) {
        Peca filtro = new Peca();
        filtro.setId(id);
        List<?> resultados = fachada.consultar(filtro);
        if (resultados == null || resultados.isEmpty()) {
            return ResponseEntity.badRequest().body("Peça não encontrada para entrada de estoque.");
        }
        Peca pecaExistente = (Peca) resultados.get(0);
        pecaExistente.setQuantidadeEntrada(dadosEntrada.getQuantidadeEntrada());
        pecaExistente.setFornecedorEntrada(dadosEntrada.getFornecedorEntrada());
        pecaExistente.setDataEntrada(dadosEntrada.getDataEntrada());
        if (dadosEntrada.getCusto() != null) {
            pecaExistente.setCusto(dadosEntrada.getCusto());
        }
        String erro = fachada.alterar(pecaExistente);
        if (erro != null) {
            return ResponseEntity.badRequest().body(erro);
        }
        return ResponseEntity.ok("Entrada de estoque registrada com sucesso (RF0051 / RN0051).");
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> buscarPorId(@PathVariable Long id) {
        Peca peca = new Peca();
        peca.setId(id);
        List<?> resultados = fachada.consultar(peca);
        if (resultados != null && !resultados.isEmpty()) {
            return ResponseEntity.ok(resultados.get(0));
        }
        return ResponseEntity.notFound().build();
    }
}
