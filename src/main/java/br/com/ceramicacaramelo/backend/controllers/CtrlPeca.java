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
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "10") int size) {
        Peca pecaFiltro = new Peca();
        if (termo != null && !termo.trim().isEmpty()) {
            pecaFiltro.setNome(termo);
        }
        if (categoria != null && !categoria.trim().isEmpty() && !categoria.equalsIgnoreCase("all")) {
            pecaFiltro.setCategoria(categoria);
        }
        return ResponseEntity.ok(fachada.consultarPaginado(pecaFiltro, page, size));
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
