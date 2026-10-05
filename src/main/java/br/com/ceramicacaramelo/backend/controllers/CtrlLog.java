package br.com.ceramicacaramelo.backend.controllers;

import br.com.ceramicacaramelo.backend.domain.LogTransacao;
import br.com.ceramicacaramelo.backend.facade.IFacade;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/logs")
public class CtrlLog {

    @Autowired
    private IFacade fachada;

    @GetMapping
    public ResponseEntity<?> consultar(@RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(fachada.consultarPaginado(new LogTransacao(), page, size));
    }
}
