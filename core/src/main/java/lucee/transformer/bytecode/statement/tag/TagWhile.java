/**
 * Copyright (c) 2014, the Railo Company Ltd.
 * Copyright (c) 2015, Lucee Association Switzerland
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
 */
package lucee.transformer.bytecode.statement.tag;

import org.objectweb.asm.Label;

import lucee.transformer.Factory;
import lucee.transformer.Position;
import lucee.transformer.TransformerException;
import lucee.transformer.bytecode.BytecodeContext;
import lucee.transformer.bytecode.statement.FlowControlBreak;
import lucee.transformer.bytecode.statement.FlowControlContinue;
import lucee.transformer.bytecode.util.InterruptHandlerInjector;
import lucee.transformer.bytecode.visitor.WhileVisitor;
import lucee.transformer.expression.Expression;

public final class TagWhile extends TagBaseNoFinal implements FlowControlBreak, FlowControlContinue {

	private int loopInterruptInterval; // 0 if not set

	public void setLoopInterruptInterval(int interval) {
		this.loopInterruptInterval = interval;
	}

	public int getLoopInterruptInterval() {
		return loopInterruptInterval;
	}

	private WhileVisitor wv;
	private String label;

	public TagWhile(Factory f, Position start, Position end) {
		super(f, start, end);
	}

	/**
	 * @see lucee.transformer.bytecode.statement.StatementBase#_writeOut(lucee.transformer.bytecode.BytecodeContext)
	 */
	@Override
	public void _writeOut(BytecodeContext bc) throws TransformerException {
		wv = new WhileVisitor(InterruptHandlerInjector.getInterval(bc, this));
		wv.visitBeforeExpression(bc);
		getAttribute("condition").getValue().writeOut(bc, Expression.MODE_VALUE);
		wv.visitAfterExpressionBeforeBody(bc);
		getBody().writeOut(bc);
		wv.visitAfterBody(bc, getEnd());
	}

	/**
	 * @see lucee.transformer.statement.FlowControl#getLabel()
	 */
	@Override
	public Label getBreakLabel() {
		return wv.getBreakLabel();
	}

	/**
	 * @see lucee.transformer.statement.FlowControl#getLabel()
	 */
	@Override
	public Label getContinueLabel() {
		return wv.getContinueLabel();
	}

	@Override
	public String getLabel() {
		return label;
	}

	public void setLabel(String label) {
		this.label = label;
	}

}