package simuladorso;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Queue;

/**
 *
 * @author Javier Zepeda
 */
public class SimuladorSO {
    static int procesadores;
    static int hilos;
    static List<CPU> cpus = new ArrayList<>();
    static Queue<Proceso> colaListos = new LinkedList<>();
    static List<Proceso> colaTerminados = new ArrayList<>();
    static Map<Integer, List<Proceso>> hijosPorPadre = new HashMap<>();
    
    public static void main(String[] args) {
        String rutaArchivo = "configuracion.txt"; // <-- Nombre del archivo de entrada

        // Leer configuración y procesos
        List<Proceso> procesos = leerArchivo(rutaArchivo);

        // Inicializar CPUs lógicos
        inicializarCPUs();

        // Cargar procesos iniciales a la cola
        for (Proceso p : procesos) {
            colaListos.add(p);

            // Registrar hijos
            if (p.ppid != 0) {
                hijosPorPadre.putIfAbsent(p.ppid, new ArrayList<>());
                hijosPorPadre.get(p.ppid).add(p);
            }

            // Si el proceso tiene hilos, generar hijos "automáticos"
            for (int i = 0; i < p.hilos; i++) {
                int nuevoPid = procesos.size() + colaListos.size() + i + 1;
                Proceso hijo = new Proceso(nuevoPid, p.pid, p.nombre + "_h" + i,
                        p.registros, p.tamano, 0, p.quantum, p.iteraciones);
                colaListos.add(hijo);

                hijosPorPadre.putIfAbsent(p.pid, new ArrayList<>());
                hijosPorPadre.get(p.pid).add(hijo);
            }
        }

        // Iniciar simulación
        simular();
    }
    
    static List<Proceso> leerArchivo(String rutaArchivo) {
        List<Proceso> procesos = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(new FileReader(rutaArchivo))) {
            String linea;

            // Leer configuración (N y K)
            while ((linea = br.readLine()) != null) {
                linea = linea.trim();
                if (linea.isEmpty()) continue;

                if (linea.startsWith("Procesadores")) {
                    String[] partes = linea.split("\\s+");
                    String numero = partes[1].replace("[", "").replace("]", "");
                    procesadores = Integer.parseInt(numero);
                } else if (linea.startsWith("Hilos")) {
                    String[] partes = linea.split("\\s+");
                    String numero = partes[1].replace("[", "").replace("]", "");
                    hilos = Integer.parseInt(numero);
                    break;
                }
            }

            // Leer procesos
            while ((linea = br.readLine()) != null) {
                linea = linea.trim();
                if (linea.isEmpty()) continue;

                // Separar por "|"
                String[] partes = linea.split("\\|");
                int pid = Integer.parseInt(partes[0].trim());
                int ppid = Integer.parseInt(partes[1].trim());
                String nombre = partes[2].trim();
                int registros = Integer.parseInt(partes[3].trim());
                int tamano = Integer.parseInt(partes[4].trim());
                int hilos = Integer.parseInt(partes[5].trim());
                int quantum = Integer.parseInt(partes[6].trim());
                int iteraciones = Integer.parseInt(partes[7].trim());

                Proceso p = new Proceso(pid, ppid, nombre, registros, tamano, hilos, quantum, iteraciones);
                procesos.add(p);
            }

        } catch (IOException e) {
            System.err.println("Error al leer el archivo: " + e.getMessage());
        }

        return procesos;
    }
    
    static void inicializarCPUs() {
        int id = 0;
        for (int i = 0; i < procesadores; i++) {
            for (int j = 0; j < hilos; j++) {
                CPU cpu = new CPU();
                cpu.id = id++;
                cpus.add(cpu);
            }
        }
    }
    
    static void simular() {
        int tick = 0;

        while (!colaListos.isEmpty() || hayProcesosEnCPU()) {
            System.out.println("Tick " + tick);

            // Liberar CPUs que ya terminaron su quantum
            for (CPU cpu : cpus) {
                if (cpu.actual != null) {
                    Proceso p = cpu.actual;
                    p.quantumRestante--;
                    if (p.quantumRestante == 0) {
                        p.iteracionesRestantes--;

                        if (p.iteracionesRestantes > 0) {
                            p.quantumRestante = p.quantum; // reset quantum
                            colaListos.add(p);
                        } else {
                            p.terminado = true;
                            colaTerminados.add(p);
                        }
                        cpu.actual = null; // liberar CPU
                    }
                }
            }

            // Asignar nuevos procesos a CPUs libres
            for (CPU cpu : cpus) {
                if (cpu.libre() && !colaListos.isEmpty()) {
                    cpu.actual = colaListos.poll();
                }
            }

            // Mostrar estado
            for (CPU cpu : cpus) {
                if (cpu.actual != null) {
                    System.out.printf("  CPU%02d: %s%n", cpu.id, cpu.actual);
                } else {
                    System.out.printf("  CPU%02d: (libre)%n", cpu.id);
                }
            }

            tick++;
            System.out.println();
        }

        System.out.println("Simulación terminada.");
        System.out.println("Procesos terminados: " + colaTerminados.size());
    }
    
    static boolean hayProcesosEnCPU() {
        for (CPU cpu : cpus) {
            if (cpu.actual != null) return true;
        }
        return false;
    }

    static class Proceso {

        int pid;                 
        int ppid;                
        String nombre;           
        int registros;           
        int tamano;              
        int hilos;               
        int quantum;             
        int iteraciones;         

        // Variables de control en simulación
        int quantumRestante;
        int iteracionesRestantes;
        boolean terminado;

        public Proceso(int pid, int ppid, String nombre, int registros, int tamano,
                int hilos, int quantum, int iteraciones) {
            this.pid = pid;
            this.ppid = ppid;
            this.nombre = nombre;
            this.registros = registros;
            this.tamano = tamano;
            this.hilos = hilos;
            this.quantum = quantum;
            this.iteraciones = iteraciones;

            this.quantumRestante = quantum;
            this.iteracionesRestantes = iteraciones;
            this.terminado = false;
        }

        @Override
        public String toString() {
            return String.format("PID=%d (PPID=%d, %s, Q=%d, Iter=%d)",
                    pid, ppid, nombre, quantumRestante, iteracionesRestantes);
        }
    }
    // Clase CPU lógico

    static class CPU {

        int id;
        Proceso actual;

        boolean libre() {
            return actual == null;
        }
    }

}
