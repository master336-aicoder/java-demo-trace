package com.example.trace.agent;

import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.matcher.ElementMatchers;

import java.lang.instrument.Instrumentation;

/**
 * Minimal but real javaagent, in the same spirit as SkyWalking's agent core:
 *
 *   premain -> Instrumentation -> ClassFileTransformer -> Byte Buddy Advice
 *
 * SkyWalking adds plugin discovery (skywalking-plugin.def), WitnessClass
 * version checks, InstanceMethodsInterceptPoint / ConstructorInterceptPoint,
 * Interceptor classes loaded by a dedicated plugin ClassLoader, and a
 * ClassMatch DSL. Here the plugin is hard-coded to one class and one method
 * matcher to keep the mechanism visible.
 */
public final class TraceAgent {

    private TraceAgent() {
    }

    public static void premain(String agentArgs, Instrumentation instrumentation) {
        String target = (agentArgs == null || agentArgs.isEmpty())
                ? "com.example.trace.demo.BusinessService" : agentArgs;
        System.out.println("[agent] premain: enhancing " + target);

        new AgentBuilder.Default()
                // RETRANSFORMATION also covers classes loaded before the agent.
                // Requires Can-Retransform-Classes: true in the manifest.
                .with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
                // Advice only rewrites method bodies; no fields/methods are added,
                // so the class layout stays unchanged and hot-swap stays legal.
                .disableClassFormatChanges()
                .type(ElementMatchers.named(target))
                .transform((builder, type, classLoader, module, protectionDomain) ->
                        builder.visit(Advice.to(MethodAdvice.class).on(
                                ElementMatchers.isMethod()
                                        .and(ElementMatchers.not(ElementMatchers.isConstructor()))
                                        .and(ElementMatchers.nameStartsWith("do")))))
                .installOn(instrumentation);
    }
}
