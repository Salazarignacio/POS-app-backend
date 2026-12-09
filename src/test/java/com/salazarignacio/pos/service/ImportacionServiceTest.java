package com.salazarignacio.pos.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.salazarignacio.pos.dao.ProductoDAO;
import com.salazarignacio.pos.model.ImportacionProductos;
import com.salazarignacio.pos.model.ImportacionProductos.Renglon;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ImportacionServiceTest {

    @Mock
    private ProductoDAO productoDAO;

    @InjectMocks
    private ImportacionService service;

    private static ImportacionProductos pedido(Renglon... renglones) {
        ImportacionProductos p = new ImportacionProductos();
        p.setProveedorId(3L);
        p.setProductos(new ArrayList<>(List.of(renglones)));
        return p;
    }

    private static Renglon fila(int fila, String codigo, String articulo, String categoria, Double precio) {
        Renglon r = new Renglon(codigo, articulo, categoria, precio);
        r.setFila(fila);
        return r;
    }

    @Test
    @SuppressWarnings("unchecked")
    void limpiaLosDatosYLosGuardaConElProveedor() throws Exception {
        when(productoDAO.importar(any(), eq(3L), eq("marta"), any()))
                .thenReturn(new ImportacionProductos.Resultado(1, 1, 0));

        var r = service.importar(pedido(
                new Renglon(" 779 1234 ", "  Yerba   Taragüí 1 kg ", " Almacén ", 2500.456),
                new Renglon("780", "Fideos", null, 900.0)), "marta");

        assertThat(r.creados()).isEqualTo(1);
        ArgumentCaptor<List<Renglon>> guardados = ArgumentCaptor.forClass(List.class);
        verify(productoDAO).importar(guardados.capture(), eq(3L), eq("marta"), any());
        Renglon yerba = guardados.getValue().get(0);
        assertThat(yerba.getCodigo()).isEqualTo("7791234");
        assertThat(yerba.getArticulo()).isEqualTo("Yerba Taragüí 1 kg");
        assertThat(yerba.getCategoria()).isEqualTo("Almacén");
        assertThat(yerba.getPrecio()).isEqualTo(2500.46);
        assertThat(guardados.getValue().get(1).getCategoria()).isEmpty();
    }

    @Test
    void unaListaVaciaNoSeImporta() {
        assertThatThrownBy(() -> service.importar(pedido(), "marta"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no tiene productos");
    }

    @Test
    void conFilasMalasNoSeGuardaNadaYDiceCualesCorregir() throws Exception {
        assertThatThrownBy(() -> service.importar(pedido(
                fila(2, "779", "Yerba", "", 2500.0),
                fila(3, "", "Sin código", "", 100.0),
                fila(4, "781", " ", "", 100.0),
                fila(5, "782", "Sin precio", "", null),
                fila(6, "783", "Precio cero", "", 0.0),
                fila(7, "779", "Repetida", "", 100.0)), "marta"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No se importó nada")
                .hasMessageContaining("fila 3: sin código")
                .hasMessageContaining("fila 4: sin nombre")
                .hasMessageContaining("fila 5: sin precio")
                .hasMessageContaining("fila 6: sin precio")
                .hasMessageContaining("fila 7: el código 779 está repetido (fila 2)");
        verify(productoDAO, never()).importar(any(), any(), any(), any());
    }

    @Test
    void losTextosDemasiadoLargosSeRechazan() {
        assertThatThrownBy(() -> service.importar(pedido(
                new Renglon("1".repeat(51), "Algo", "", 10.0),
                new Renglon("2", "x".repeat(101), "", 10.0),
                new Renglon("3", "Algo", "c".repeat(51), 10.0)), "marta"))
                .hasMessageContaining("fila 1: el código tiene más de 50")
                .hasMessageContaining("fila 2: el nombre tiene más de 100")
                .hasMessageContaining("fila 3: la categoría tiene más de 50");
    }

    @Test
    void conMuchosErroresMuestraLosPrimerosYCuantosMasHay() {
        Renglon[] malos = new Renglon[15];
        for (int i = 0; i < 15; i++) {
            malos[i] = new Renglon("c" + i, "Algo", "", null);
        }
        assertThatThrownBy(() -> service.importar(pedido(malos), "marta"))
                .hasMessageContaining("fila 10: sin precio")
                .hasMessageContaining("(y 5 más)");
    }

    @Test
    void hayUnMaximoPorImportacion() {
        Renglon[] muchos = new Renglon[ImportacionService.MAX_PRODUCTOS + 1];
        for (int i = 0; i < muchos.length; i++) {
            muchos[i] = new Renglon("c" + i, "Algo", "", 10.0);
        }
        assertThatThrownBy(() -> service.importar(pedido(muchos), "marta"))
                .hasMessageContaining("hasta 20000");
    }
}
