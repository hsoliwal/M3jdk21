// SPDX-License-Identifier: Apache-2.0
package jdk.m3.tooling.mop;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Command-line arguments in the one form every tool here accepts: positional arguments, boolean flags
 * {@code --name}, and options {@code --name=value}.
 *
 * @param args the raw arguments
 */
public record CliOptions(List<String> args) {
    /**
     * Wraps raw arguments.
     *
     * @param args the arguments
     * @return the options
     */
    public static CliOptions parse(String... args) {
        return new CliOptions(List.of(args));
    }

    /**
     * A positional argument.
     *
     * @param index the 0-based index among arguments not starting with {@code --}
     * @return the argument
     * @throws IllegalArgumentException if it is missing
     */
    public String positional(int index) {
        List<String> positional = args.stream().filter(a -> !a.startsWith("--")).toList();
        if (index >= positional.size()) {
            throw new IllegalArgumentException("missing positional argument #" + (index + 1));
        }
        return positional.get(index);
    }

    /**
     * Every positional argument from an index on.
     *
     * @param from the first 0-based index
     * @return the arguments in order
     */
    public List<String> positionalFrom(int from) {
        return args.stream().filter(a -> !a.startsWith("--")).skip(from).toList();
    }

    /**
     * Tells whether a boolean flag is present.
     *
     * @param name the flag including {@code --}
     * @return true when given
     */
    public boolean flag(String name) {
        return args.contains(name);
    }

    /**
     * The value of an option {@code --name=value}; the last occurrence wins.
     *
     * @param name the option including {@code --}
     * @return the value when given
     */
    public Optional<String> value(String name) {
        String prefix = name + "=";
        return args.stream().filter(a -> a.startsWith(prefix)).map(a -> a.substring(prefix.length()))
                .reduce((first, last) -> last);
    }

    /**
     * An integer option.
     *
     * @param name     the option including {@code --}
     * @param fallback the value when the option is absent
     * @return the value
     */
    public int intValue(String name, int fallback) {
        return value(name).map(Integer::parseInt).orElse(fallback);
    }

    /**
     * A comma-separated list option.
     *
     * @param name the option including {@code --}
     * @return the items, empty when absent
     */
    public List<String> listValue(String name) {
        return value(name).map(v -> Arrays.stream(v.split(",")).filter(s -> !s.isBlank()).toList()).orElse(List.of());
    }
}
