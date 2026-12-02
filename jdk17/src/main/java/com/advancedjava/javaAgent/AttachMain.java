package com.advancedjava.javaAgent;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 动态 attach Java Agent 的示例入口。
 *
 * <p>运行该类后，会枚举当前 JVM 列表，查找目标演示进程，
 * 然后把包含 {@code agentmain} 的 Agent JAR 动态加载到目标 JVM 中。
 */
public class AttachMain {

    /**
     * 查找目标 JVM，并把 Agent JAR 动态加载进去。
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("用法：AttachMain <agent-jar>");
        }
        Path jar = Path.of(args[0]).toAbsolutePath();
        if (!Files.isRegularFile(jar)) {
            throw new IllegalArgumentException("找不到 Agent JAR: " + jar);
        }

        for (VirtualMachineDescriptor target : VirtualMachine.list()) {
            String displayName = target.displayName();
            String mainClass = AgentTest.class.getName();
            if (displayName.equals(mainClass) || displayName.startsWith(mainClass + " ")) {
                System.out.println("正在加载 Agent，目标进程 PID=" + target.id());
                VirtualMachine vm = VirtualMachine.attach(target);
                try {
                    vm.loadAgent(jar.toString());
                } finally {
                    vm.detach();
                }
                return;
            }
        }
        throw new IllegalStateException("未找到目标进程，请先启动 " + AgentTest.class.getName());
    }
}
