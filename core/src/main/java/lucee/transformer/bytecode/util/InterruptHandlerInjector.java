/**
 * Copyright (c) 2026, Lucee Association Switzerland
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 *
 **/
package lucee.transformer.bytecode.util;

import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.GeneratorAdapter;
import org.objectweb.asm.commons.Method;

import lucee.runtime.util.InterruptCheck;

/**
 * Emits cheap interruption polling into loops, so a request timeout (thread interrupt) can end a
 * tight loop gracefully instead of requiring Thread.stop.
 * <p>
 * Usage: call {@link #writeLoopInit} once before the loop is entered, and {@link #writeLoopTick} at
 * the loop's continue target, so every iteration (including those ending in "continue") is counted.
 */
public final class InterruptHandlerInjector {

	private static final int CHECK_EVERY = 1024;
	private static final Type TYPE_CHECK = Type.getType(InterruptCheck.class);
	private static final Method METHOD_CHECK = new Method("check", Type.VOID_TYPE, new Type[] {});

	private InterruptHandlerInjector() {
	}

	/** allocates the iteration counter, loaded with the number of iterations until the next poll */
	public static int writeLoopInit(GeneratorAdapter adapter) {
		final int counter = adapter.newLocal(Type.INT_TYPE);
		adapter.push(CHECK_EVERY);
		adapter.storeLocal(counter, Type.INT_TYPE);
		return counter;
	}

	/**
	 * counts one iteration down, and polls the interrupt state when the counter reaches zero (every
	 * CHECK_EVERY iterations). Counting down to zero keeps the hot path to a decrement and a test against
	 * zero, the reload of the counter only happens on the slow path.
	 */
	public static void writeLoopTick(GeneratorAdapter adapter, int counter) {
		Label skip = new Label();
		adapter.iinc(counter, -1);
		adapter.loadLocal(counter, Type.INT_TYPE);
		adapter.ifZCmp(Opcodes.IFNE, skip);
		adapter.push(CHECK_EVERY);
		adapter.storeLocal(counter, Type.INT_TYPE);
		adapter.invokeStatic(TYPE_CHECK, METHOD_CHECK);
		adapter.visitLabel(skip);
	}
}
