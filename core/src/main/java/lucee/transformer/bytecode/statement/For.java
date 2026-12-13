/**
 *
 * Copyright (c) 2014, the Railo Company Ltd. All rights reserved.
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
package lucee.transformer.bytecode.statement;

import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.GeneratorAdapter;

import lucee.runtime.type.Struct;
import lucee.runtime.type.StructImpl;
import lucee.runtime.type.util.KeyConstants;
import lucee.transformer.Body;
import lucee.transformer.Factory;
import lucee.transformer.Position;
import lucee.transformer.TransformerException;
import lucee.transformer.bytecode.BytecodeContext;
import lucee.transformer.bytecode.util.ASMUtil;
import lucee.transformer.bytecode.util.InterruptHandlerInjector;
import lucee.transformer.expression.Expression;
import lucee.transformer.statement.HasBody;

public final class For extends StatementBaseNoFinal implements FlowControlBreak, FlowControlContinue, HasBody {

	private Expression init;
	private Expression condition;
	private Expression update;
	private Body body;

	// private static final int I=1;

	Label beforeUpdate = new Label();
	Label end = new Label();
	private String label;

	/**
	 * Constructor of the class
	 * 
	 * @param f
	 * @param init
	 * @param condition
	 * @param update
	 * @param body
	 * @param start
	 * @param end
	 * @param label
	 */
	public For(Factory f, Expression init, Expression condition, Expression update, Body body, Position start, Position end, String label) {
		super(f, start, end);
		this.init = init;
		this.condition = condition;
		this.update = update;
		this.body = body;
		this.label = label;
		body.setParent(this);

	}

	@Override
	public void _writeOut(BytecodeContext bc) throws TransformerException {
		beforeUpdate = new Label(); // LDEV-5922 fresh labels per emission, a finally body is written more than once
		end = new Label();
		GeneratorAdapter adapter = bc.getAdapter();
		Label beforeInit = new Label();
		Label afterInit = new Label();
		Label afterUpdate = new Label();
		final int interval = InterruptHandlerInjector.getInterval(bc, this);
		final int loopCounter = InterruptHandlerInjector.writeLoopInit(adapter, interval);

		bc.visitLine(getStart());
		adapter.visitLabel(beforeInit);
		if (init != null) {
			init.writeOut(bc, Expression.MODE_VALUE);
			adapter.pop();
		}
		adapter.visitJumpInsn(Opcodes.GOTO, afterUpdate);
		adapter.visitLabel(afterInit);

		body.writeOut(bc);

		adapter.visitLabel(beforeUpdate);
		InterruptHandlerInjector.writeLoopTick(adapter, loopCounter, interval);
		// ExpressionUtil.visitLine(bc, getStartLine());
		if (update != null) {
			update.writeOut(bc, Expression.MODE_VALUE);
			ASMUtil.pop(adapter, update, Expression.MODE_VALUE);
		}
		// ExpressionUtil.visitLine(bc, getStartLine());
		adapter.visitLabel(afterUpdate);

		if (condition != null) condition.writeOut(bc, Expression.MODE_VALUE);
		else bc.getFactory().TRUE().writeOut(bc, Expression.MODE_VALUE);
		adapter.visitJumpInsn(Opcodes.IFNE, afterInit);
		// ExpressionUtil.visitLine(bc, getEndLine());
		adapter.visitLabel(end);

	}

	@Override
	public Label getBreakLabel() {
		return end;
	}

	@Override
	public Label getContinueLabel() {
		return beforeUpdate;
	}

	@Override
	public Body getBody() {
		return body;
	}

	@Override
	public String getLabel() {
		return label;
	}

	@Override
	public void dump(Struct sct) {
		super.dump(sct);
		sct.setEL(KeyConstants._type, "ForStatement");

		// label
		if ( label != null ) {
			sct.setEL(KeyConstants._label, label);
		}

		// init
		if ( this.init != null ) {
			Struct init = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			this.init.dump(init);
			sct.setEL(KeyConstants._init, init);
		}
		// test
		if ( condition != null ) {
			Struct test = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			condition.dump(test);
			sct.setEL(KeyConstants._test, test);
		}
		// alternate
		if ( this.update != null ) {
			Struct update = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			this.update.dump(update);
			sct.setEL(KeyConstants._update, update);
		}
		// body
		{
			Struct body = new StructImpl(StructImpl.TYPE_LINKED_NOT_SYNC, 8);
			this.body.dump(body);
			sct.setEL(KeyConstants._body, body);
		}
	}
}